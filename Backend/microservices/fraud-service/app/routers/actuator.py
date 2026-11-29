from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse
from sqlalchemy import text
from sqlalchemy.orm import Session

from app.config import settings
from app.database import get_db

router = APIRouter(prefix="/actuator", tags=["Actuator"])


@router.get("/health")
def health(db: Session = Depends(get_db)) -> JSONResponse:
    db_status = "UP"
    db_details = {"database": "PostgreSQL"}
    try:
        db.execute(text("SELECT 1"))
    except Exception as exc:
        db_status = "DOWN"
        db_details["error"] = str(exc)

    overall_status = "UP" if db_status == "UP" else "DOWN"
    status_code = 200 if overall_status == "UP" else 503
    return JSONResponse(
        status_code=status_code,
        content={
            "status": overall_status,
            "components": {
                "db": {
                    "status": db_status,
                    "details": db_details,
                },
                "ping": {"status": "UP"},
            },
        },
    )


@router.get("/info")
def info() -> dict:
    return {
        "app": {
            "name": settings.info_app_name,
            "version": settings.info_app_version,
            "description": settings.info_app_description,
        }
    }


@router.get("/metrics")
def metrics() -> dict:
    return {
        "names": [
            "http.server.requests",
            "process.uptime",
        ]
    }
