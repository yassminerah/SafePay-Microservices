
import asyncio
import logging
import os
import socket

import py_eureka_client.eureka_client as eureka_client

from app.config import settings

logger = logging.getLogger(__name__)


def _get_local_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"


def _get_server_port() -> int:
    raw_port = os.getenv("SERVER_PORT", str(settings.server_port))

    try:
        port = int(raw_port)
    except ValueError as exc:
        raise ValueError(f"Invalid SERVER_PORT: {raw_port}") from exc

    if not 1 <= port <= 65535:
        raise ValueError(f"SERVER_PORT out of range: {port}")

    return port


async def start_eureka() -> None:

    if (
            not settings.eureka_client_register_with_eureka
            and not settings.eureka_client_fetch_registry
    ):
        logger.info("Eureka client disabled")
        return

    # Adresse de l'instance
    host = (
        _get_local_ip()
        if settings.eureka_instance_prefer_ip_address
        else socket.gethostname()
    )

    # Port dynamique de l'instance
    port = _get_server_port()

    # Identifiant unique pour chaque instance
    app_name = settings.spring_application_name
    instance_id = f"{app_name}:{port}"

    base_url = f"http://{host}:{port}"

    try:
        await asyncio.wait_for(
            eureka_client.init_async(
                eureka_server=(
                    settings.eureka_client_service_url_defaultzone
                ),
                app_name=app_name,
                instance_port=port,
                instance_host=host,
                instance_ip=(
                    host
                    if settings.eureka_instance_prefer_ip_address
                    else None
                ),
                instance_id=instance_id,
                health_check_url=f"{base_url}/actuator/health",
                status_page_url=f"{base_url}/actuator/info",
                home_page_url=f"{base_url}/",
                should_register=(
                    settings.eureka_client_register_with_eureka
                ),
                should_discover=(
                    settings.eureka_client_fetch_registry
                ),
            ),
            timeout=5.0,
        )

        logger.info(
            "Eureka initialized | Server: %s | Service: %s | "
            "Instance: %s | Host: %s | Port: %s",
            settings.eureka_client_service_url_defaultzone,
            app_name,
            instance_id,
            host,
            port,
        )

    except asyncio.TimeoutError:
        logger.warning(
            "Eureka connection timeout | Server: %s | Instance: %s",
            settings.eureka_client_service_url_defaultzone,
            instance_id,
        )

    except Exception as exc:
        logger.warning(
            "Could not initialize Eureka | Server: %s | "
            "Instance: %s | Error: %s",
            settings.eureka_client_service_url_defaultzone,
            instance_id,
            exc,
        )


async def stop_eureka() -> None:

    if (
            not settings.eureka_client_register_with_eureka
            and not settings.eureka_client_fetch_registry
    ):
        return

    try:
        await eureka_client.stop_async()
        logger.info("Eureka client stopped")

    except Exception as exc:
        logger.warning("Error stopping Eureka client: %s", exc)
