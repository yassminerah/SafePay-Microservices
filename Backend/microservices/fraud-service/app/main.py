import logging
from contextlib import asynccontextmanager

import uvicorn
from fastapi import FastAPI

from app.config import settings
from app.database import Base, engine
from app.eureka import start_eureka, stop_eureka
from app.exceptions import register_exception_handlers
from app.messaging import start_messaging
from app.routers import actuator_router, admin_fraud_router, internal_fraud_router
from app.routers.client_fraud import router as client_fraud_router
from app.monitoring import metrics, observe_request

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Equivalent to spring.jpa.hibernate.ddl-auto=update
    try:
        Base.metadata.create_all(bind=engine)
    except Exception as exc:
        logger.warning("Database initialization skipped or failed at startup: %s", exc)

    await start_eureka()
    stop, thread = start_messaging()
    try:
        yield
    finally:
        stop.set()
        thread.join(timeout=5)
        await stop_eureka()


def create_app(enable_lifespan: bool = True) -> FastAPI:
    app = FastAPI(
        title="SafePay - Fraud Detection Service (MS5)",
        description="Evalue le risque avant tout debit, conserve les motifs et gere les alertes et leur revue humaine.",
        version=settings.info_app_version,
        docs_url=settings.springdoc_swagger_ui_path,
        openapi_url=settings.springdoc_api_docs_path,
        lifespan=lifespan if enable_lifespan else None,
    )

    register_exception_handlers(app)
    app.middleware("http")(observe_request)
    app.add_api_route("/actuator/prometheus", metrics, methods=["GET"], include_in_schema=False)

    app.include_router(internal_fraud_router)
    app.include_router(admin_fraud_router)
    app.include_router(client_fraud_router)
    app.include_router(actuator_router)

    return app


app = create_app()


if __name__ == "__main__":
    uvicorn.run(
        "app.main:app",
        host="0.0.0.0",
        port=settings.server_port,
        reload=False,
    )
