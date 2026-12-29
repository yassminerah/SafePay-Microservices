import base64
import os
import secrets
import time

from fastapi import HTTPException, Request, Response
from prometheus_client import Counter, Gauge, Histogram, generate_latest, CONTENT_TYPE_LATEST
from sqlalchemy import func, select

from app.database import SessionLocal
from app.models.entities import FraudAlert, FraudCheck, OutboxEvent
from app.models.enums import AlertStatus, FraudVerdict

REQUESTS = Counter("safepay_http_requests_total", "Requetes HTTP", ["method", "route", "status"])
LATENCY = Histogram("safepay_http_request_duration_seconds", "Latence HTTP", ["method", "route"],
                    buckets=(.01, .05, .1, .25, .5, 1, 2, 5, 10))
ALERTS = Gauge("safepay_fraud_alerts", "Nombre d'alertes par statut", ["status"])
CHECKS = Gauge("safepay_fraud_checks", "Nombre de verifications par verdict", ["verdict"])
OUTBOX = Gauge("safepay_fraud_outbox_pending", "Evenements en attente de publication")


async def observe_request(request: Request, call_next):
    started = time.monotonic()
    status = 500
    try:
        response = await call_next(request)
        status = response.status_code
        return response
    finally:
        route = getattr(request.scope.get("route"), "path", "UNMATCHED")
        # Le template de route remplace les UUID ; aucun chemin brut ou query string.
        method = request.method if request.method in {"GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"} else "OTHER"
        REQUESTS.labels(method, route, str(status)).inc()
        LATENCY.labels(method, route).observe(time.monotonic() - started)


def metrics(request: Request) -> Response:
    password = os.getenv("METRICS_PASSWORD", "")
    auth = request.headers.get("authorization", "")
    valid = False
    if password and auth.startswith("Basic "):
        try:
            username, supplied = base64.b64decode(auth[6:], validate=True).decode().split(":", 1)
            valid = secrets.compare_digest(username, "safepay-metrics") and secrets.compare_digest(supplied, password)
        except (ValueError, UnicodeDecodeError):
            pass
    if not valid:
        raise HTTPException(401, "Acces aux metriques refuse", headers={"WWW-Authenticate": "Basic realm=metrics"})
    with SessionLocal() as db:
        for status in AlertStatus:
            ALERTS.labels(status.value).set(db.scalar(select(func.count()).select_from(FraudAlert).where(FraudAlert.status == status)) or 0)
        for verdict in FraudVerdict:
            CHECKS.labels(verdict.value).set(db.scalar(select(func.count()).select_from(FraudCheck).where(FraudCheck.verdict == verdict)) or 0)
        OUTBOX.set(db.scalar(select(func.count()).select_from(OutboxEvent).where(OutboxEvent.sent_at.is_(None))) or 0)
    return Response(content=generate_latest(), media_type=CONTENT_TYPE_LATEST)
