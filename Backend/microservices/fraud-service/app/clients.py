import logging
import threading
import time
from typing import Optional
from uuid import UUID

import httpx
from fastapi import HTTPException

from app.config import settings

logger = logging.getLogger(__name__)
_token_lock = threading.Lock()
_token: str | None = None
_expires_at = 0.0


def _service_token() -> str:
    global _token, _expires_at
    with _token_lock:
        if _token is None or time.monotonic() >= _expires_at:
            if not settings.service_client_secret:
                raise RuntimeError("SERVICE_CLIENT_SECRET manquant")
            response = httpx.post(settings.service_token_url, data={
                "grant_type": "client_credentials",
                "client_id": settings.service_client_id,
                "client_secret": settings.service_client_secret,
            }, timeout=settings.user_service_timeout_seconds)
            response.raise_for_status()
            body = response.json()
            _token = body["access_token"]
            _expires_at = time.monotonic() + max(1, int(body["expires_in"]) - 30)
        return _token


def is_user_eligible(user_id: UUID) -> bool:
    """
    Controle obligatoire avant le verdict antifraude.
    """
    url = f"{settings.user_service_url.rstrip('/')}/internal/users/{user_id}/eligibility"
    try:
        response = httpx.get(url, headers={"Authorization": f"Bearer {_service_token()}"},
                             timeout=settings.user_service_timeout_seconds)
        if response.status_code == 200:
            data = response.json()
            eligible = data.get("eligible")
            if isinstance(eligible, bool):
                return eligible
        logger.warning("User eligibility check returned HTTP %s for %s", response.status_code, user_id)
    except Exception as exc:
        logger.warning("User Service unavailable for eligibility check (%s): %s", user_id, exc)
    raise HTTPException(status_code=503, detail="Controle utilisateur indisponible")


def current_user_id(authorization: str) -> UUID:
    try:
        response = httpx.get(f"{settings.user_service_url.rstrip('/')}/api/users/me",
                             headers={"Authorization": authorization},
                             timeout=settings.user_service_timeout_seconds)
        if response.status_code != 200:
            raise HTTPException(status_code=response.status_code, detail="Profil client indisponible")
        return UUID(response.json()["id"])
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(status_code=503, detail="User Service indisponible") from exc
