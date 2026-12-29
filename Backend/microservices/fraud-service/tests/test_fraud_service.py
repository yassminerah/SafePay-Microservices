import uuid
from datetime import datetime, timedelta, timezone
from types import SimpleNamespace

import jwt
from cryptography.hazmat.primitives.asymmetric import rsa
from decimal import Decimal

import pytest
from fastapi.testclient import TestClient
from fastapi import HTTPException
from sqlalchemy import create_engine
from sqlalchemy import select
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.config import settings
from app.database import Base, get_db
from app.main import create_app
from app.auth import require_fraud_analyst, require_service, require_client
from app.auth import jwks
from app.models.entities import FraudDecisionHistory, PaymentOutcome
from app.messaging import _handle_payment_event


@pytest.fixture()
def client(monkeypatch):
    monkeypatch.setattr("app.services.fraud_check_service.is_user_eligible", lambda _: True)
    engine = create_engine(
        "sqlite:///:memory:",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    TestingSessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
    Base.metadata.create_all(bind=engine)

    app = create_app(enable_lifespan=False)

    def override_get_db():
        db = TestingSessionLocal()
        try:
            yield db
        finally:
            db.close()

    app.dependency_overrides[get_db] = override_get_db
    app.dependency_overrides[require_fraud_analyst] = lambda: uuid.UUID("33333333-3333-3333-3333-333333333333")
    app.dependency_overrides[require_service] = lambda: uuid.UUID("44444444-4444-4444-4444-444444444444")
    app.dependency_overrides[require_client] = lambda: uuid.UUID("11111111-1111-1111-1111-111111111111")

    with TestClient(app, raise_server_exceptions=False) as test_client:
        yield test_client

    Base.metadata.drop_all(bind=engine)


def test_fraud_routes_require_signed_analyst_jwt(monkeypatch):
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    monkeypatch.setattr(jwks, "get_signing_key_from_jwt", lambda token: SimpleNamespace(key=key.public_key()))
    now = datetime.now(timezone.utc)
    claims = {
        "iss": settings.keycloak_issuer,
        "iat": now,
        "exp": now + timedelta(minutes=5),
        "sub": str(uuid.uuid4()),
        "resource_access": {"user-service": {"roles": ["CLIENT"]}},
    }
    app = create_app(enable_lifespan=False)
    with TestClient(app, raise_server_exceptions=False) as test_client:
        assert test_client.get("/api/admin/fraud/alerts").status_code == 401
        assert test_client.post("/internal/fraud/checks", json={}).status_code == 401
        client_token = jwt.encode(claims, key, algorithm="RS256")
        assert test_client.get("/api/admin/fraud/alerts", headers={"Authorization": f"Bearer {client_token}"}).status_code == 403
        assert test_client.post("/internal/fraud/checks", json={},
                                headers={"Authorization": f"Bearer {client_token}"}).status_code == 403
        service_claims = {**claims, "resource_access": {"user-service": {"roles": ["SERVICE"]}}}
        service_token = jwt.encode(service_claims, key, algorithm="RS256")
        assert test_client.post("/internal/fraud/checks", json={},
                                headers={"Authorization": f"Bearer {service_token}"}).status_code == 400
        wrong_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        invalid_token = jwt.encode(claims, wrong_key, algorithm="RS256")
        assert test_client.get("/api/admin/fraud/alerts", headers={"Authorization": f"Bearer {invalid_token}"}).status_code == 401


def test_config_matches_spring_boot():
    assert settings.spring_application_name == "fraud-service"
    assert settings.server_port == 8085
    assert settings.eureka_client_service_url_defaultzone == "http://localhost:8761/eureka"
    assert settings.eureka_instance_instance_id == "fraud-service:8085"
    assert settings.safepay_fraud_amount_suspicious == Decimal("5000")
    assert settings.safepay_fraud_amount_rejected == Decimal("20000")
    assert settings.safepay_fraud_frequency_max_checks == 3
    assert settings.safepay_fraud_frequency_window_minutes == 10
    assert settings.safepay_fraud_home_country == "TN"
    assert settings.safepay_fraud_score_suspicious == 40
    assert settings.safepay_fraud_score_rejected == 80


def test_new_device_and_client_alerts_are_scoped(client, monkeypatch):
    monkeypatch.setattr("app.services.fraud_check_service.is_user_eligible", lambda _: True)
    user_a = str(uuid.uuid4())
    user_b = str(uuid.uuid4())
    def check(user, device):
        return client.post("/internal/fraud/checks", json={
            "paymentId": str(uuid.uuid4()), "userId": user, "amount": "100.00",
            "country": "TN", "deviceId": device,
        })
    first = check(user_a, "device-original")
    assert first.status_code == 200
    assert first.json()["verdict"] == "APPROVED"
    second = check(user_a, "device-nouveau")
    assert second.status_code == 200
    assert second.json()["verdict"] == "SUSPICIOUS"
    assert "NEW_DEVICE" in second.json()["rulesTriggered"]
    check(user_b, "device-original")
    monkeypatch.setattr("app.routers.client_fraud.current_user_id", lambda _: uuid.UUID(user_a))
    alerts = client.get("/api/fraud/alerts/me", headers={"Authorization": "Bearer test"})
    assert alerts.status_code == 200
    assert len(alerts.json()) == 1
    assert alerts.json()[0]["paymentId"] == second.json()["paymentId"]


def test_context_rules_and_idempotency(client):
    def check(user, amount, country="TN", device="device-001", destination=None, payment=None):
        return client.post("/internal/fraud/checks", json={
            "paymentId": payment or str(uuid.uuid4()), "userId": user,
            "amount": amount, "currency": "TND", "country": country,
            "deviceId": device, "destinationWalletId": destination,
        })

    traveler = str(uuid.uuid4())
    assert check(traveler, "100.00").json()["verdict"] == "APPROVED"
    country_change = check(traveler, "110.00", country="FR")
    assert country_change.status_code == 200
    assert set(country_change.json()["rulesTriggered"]) == {"FOREIGN_COUNTRY", "NEW_COUNTRY"}
    assert country_change.json()["verdict"] == "SUSPICIOUS"

    customer = str(uuid.uuid4())
    for amount in ("100.00", "110.00", "120.00"):
        assert check(customer, amount).json()["verdict"] == "APPROVED"
    unusual = check(customer, "1400.00")
    assert unusual.status_code == 200
    assert "UNUSUAL_AMOUNT" in unusual.json()["rulesTriggered"]

    repeat_user = str(uuid.uuid4())
    destination = str(uuid.uuid4())
    for _ in range(2):
        assert check(repeat_user, "100.00", destination=destination).json()["verdict"] == "APPROVED"
    repeated = check(repeat_user, "100.00", destination=destination)
    assert "REPETITIVE_OPERATION" in repeated.json()["rulesTriggered"]
    assert repeated.json()["verdict"] == "SUSPICIOUS"
    replay = check(repeat_user, "100.00", destination=destination,
                   payment=repeated.json()["paymentId"])
    assert replay.json()["id"] == repeated.json()["id"]
    assert check(repeat_user, "101.00", destination=destination,
                 payment=repeated.json()["paymentId"]).status_code == 409


def test_ineligible_and_unavailable_user_checks(client, monkeypatch):
    request = {"paymentId": str(uuid.uuid4()), "userId": str(uuid.uuid4()),
               "amount": "100.00", "country": "TN", "deviceId": "device-001"}
    monkeypatch.setattr("app.services.fraud_check_service.is_user_eligible", lambda _: False)
    rejected = client.post("/internal/fraud/checks", json=request)
    assert rejected.status_code == 200
    assert rejected.json()["verdict"] == "REJECTED"
    request["paymentId"] = str(uuid.uuid4())
    def unavailable(_):
        raise HTTPException(status_code=503, detail="Controle utilisateur indisponible")
    monkeypatch.setattr("app.services.fraud_check_service.is_user_eligible", unavailable)
    assert client.post("/internal/fraud/checks", json=request).status_code == 503


def test_full_fraud_scenario(client: TestClient):
    user_id = "11111111-1111-1111-1111-111111111111"
    analyst_id = "33333333-3333-3333-3333-333333333333"

    # 1. Normal transaction -> APPROVED, score 0
    r1 = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": "aaaaaaaa-0000-0000-0000-000000000001",
            "userId": user_id,
            "amount": 100,
            "country": "TN",
        },
    )
    assert r1.status_code == 200
    b1 = r1.json()
    assert b1["verdict"] == "APPROVED"
    assert b1["riskScore"] == 0
    assert b1["rulesTriggered"] == []
    assert b1["alertId"] is None

    # 2. Same paymentId and payload replays the prior verdict without a new alert.
    r_dup = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": "aaaaaaaa-0000-0000-0000-000000000001",
            "userId": user_id,
            "amount": 100,
            "country": "TN",
        },
    )
    assert r_dup.status_code == 200
    assert r_dup.json()["id"] == b1["id"]

    r_neg = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": "aaaaaaaa-0000-0000-0000-000000000099",
            "userId": user_id,
            "amount": -5,
        },
    )
    assert r_neg.status_code == 400
    assert r_neg.json()["status"] == 400

    r_missing = client.post(
        "/internal/fraud/checks",
        json={"userId": user_id, "amount": 100},
    )
    assert r_missing.status_code == 400

    # 3. Amount 6000 -> SUSPICIOUS, score 40, AMOUNT_HIGH, alertId created
    r3 = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": "aaaaaaaa-0000-0000-0000-000000000002",
            "userId": user_id,
            "amount": 6000,
            "country": "TN",
        },
    )
    assert r3.status_code == 200
    b3 = r3.json()
    assert b3["verdict"] == "SUSPICIOUS"
    assert b3["riskScore"] == 40
    assert b3["rulesTriggered"] == ["AMOUNT_HIGH"]
    assert b3["alertId"] is not None
    alert_id = b3["alertId"]
    check_id_3 = b3["id"]

    # 4. Amount 25000 -> REJECTED, score 80, AMOUNT_VERY_HIGH, no alert
    r4 = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": "aaaaaaaa-0000-0000-0000-000000000003",
            "userId": user_id,
            "amount": 25000,
            "country": "TN",
        },
    )
    assert r4.status_code == 200
    b4 = r4.json()
    assert b4["verdict"] == "REJECTED"
    assert b4["riskScore"] == 80
    assert b4["rulesTriggered"] == ["AMOUNT_VERY_HIGH"]
    assert b4["alertId"] is None

    # 5. Foreign country -> 3 previous checks already exist for user_id, so HIGH_FREQUENCY + FOREIGN_COUNTRY!
    # Wait: in README scenario, checks 1, 3, 4 are 3 checks for user_id. So check 5 is the 4th check (>= 3)!
    r5 = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": "aaaaaaaa-0000-0000-0000-000000000004",
            "userId": user_id,
            "amount": 100,
            "country": "FR",
        },
    )
    assert r5.status_code == 200
    b5 = r5.json()
    assert b5["rulesTriggered"] == ["HIGH_FREQUENCY", "FOREIGN_COUNTRY", "NEW_COUNTRY"]
    assert b5["riskScore"] == 70
    assert b5["verdict"] == "SUSPICIOUS"

    # Separate user for isolated FOREIGN_COUNTRY test -> APPROVED, score 20
    other_user = str(uuid.uuid4())
    r_foreign = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": str(uuid.uuid4()),
            "userId": other_user,
            "amount": 100,
            "country": "FR",
        },
    )
    assert r_foreign.status_code == 200
    assert r_foreign.json()["verdict"] == "APPROVED"
    assert r_foreign.json()["riskScore"] == 20
    assert r_foreign.json()["rulesTriggered"] == ["FOREIGN_COUNTRY"]

    # 6. Frequency + amount 6000 -> score 70, SUSPICIOUS
    r6 = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": "aaaaaaaa-0000-0000-0000-000000000005",
            "userId": user_id,
            "amount": 6000,
            "country": "TN",
        },
    )
    assert r6.status_code == 200
    b6 = r6.json()
    assert b6["riskScore"] == 70
    assert b6["verdict"] == "SUSPICIOUS"
    assert b6["rulesTriggered"] == ["AMOUNT_HIGH", "HIGH_FREQUENCY"]

    # Score capping at 100 (80 + 30 + 20 = 130 -> 100)
    r_cap = client.post(
        "/internal/fraud/checks",
        json={
            "paymentId": str(uuid.uuid4()),
            "userId": user_id,
            "amount": 25000,
            "country": "US",
        },
    )
    assert r_cap.status_code == 200
    assert r_cap.json()["riskScore"] == 100
    assert r_cap.json()["verdict"] == "REJECTED"

    # 7. List alerts
    r_alerts = client.get("/api/admin/fraud/alerts")
    assert r_alerts.status_code == 200
    assert len(r_alerts.json()) == 3

    r_resolved = client.get("/api/admin/fraud/alerts?status=RESOLVED")
    assert r_resolved.status_code == 200
    assert r_resolved.json() == []

    r_bad_status = client.get("/api/admin/fraud/alerts?status=XYZ")
    assert r_bad_status.status_code == 400

    # 8. Get alert by id and 404
    r_get_alert = client.get(f"/api/admin/fraud/alerts/{alert_id}")
    assert r_get_alert.status_code == 200
    assert r_get_alert.json()["id"] == alert_id

    r_missing_alert = client.get(f"/api/admin/fraud/alerts/{uuid.uuid4()}")
    assert r_missing_alert.status_code == 404

    # 9. Get check by id and 404
    r_get_check = client.get(f"/api/admin/fraud/checks/{check_id_3}")
    assert r_get_check.status_code == 200
    assert r_get_check.json()["alertId"] == alert_id

    r_missing_check = client.get(f"/api/admin/fraud/checks/{uuid.uuid4()}")
    assert r_missing_check.status_code == 404

    # 10. Decide alert: identity from JWT dependency; invalid decision -> 400; valid -> 200; replay -> 409
    r_bad_dec = client.patch(
        f"/api/admin/fraud/alerts/{alert_id}/decision",
        json={"decision": "MAYBE"},
    )
    assert r_bad_dec.status_code == 400

    r_ok_dec = client.patch(
        f"/api/admin/fraud/alerts/{alert_id}/decision",
        json={"decision": "APPROVED", "reason": "Client connu"},
    )
    assert r_ok_dec.status_code == 200
    dec_body = r_ok_dec.json()
    assert dec_body["status"] == "RESOLVED"
    assert dec_body["decision"] == "APPROVED"
    history_response = client.get(f"/api/admin/fraud/alerts/{alert_id}/history")
    assert history_response.status_code == 200
    assert len(history_response.json()) == 1
    assert history_response.json()[0]["decision"] == "APPROVED"
    assert dec_body["reason"] == "Client connu"
    assert dec_body["reviewedBy"] == analyst_id
    assert dec_body["reviewedAt"] is not None
    session = next(client.app.dependency_overrides[get_db]())
    try:
        history = session.scalars(select(FraudDecisionHistory).where(
            FraudDecisionHistory.alert_id == uuid.UUID(alert_id))).all()
        assert len(history) == 1
        assert str(history[0].reviewed_by) == analyst_id
    finally:
        session.close()

    r_replay = client.patch(
        f"/api/admin/fraud/alerts/{alert_id}/decision",
        json={"decision": "REJECTED"},
    )
    assert r_replay.status_code == 409


def test_payment_event_replay_is_idempotent(client, monkeypatch):
    session = next(client.app.dependency_overrides[get_db]())
    factory = sessionmaker(autocommit=False, autoflush=False, bind=session.bind)
    session.close()
    monkeypatch.setattr("app.messaging.SessionLocal", factory)
    payment_id = uuid.uuid4()
    body = (f'{{"paymentId":"{payment_id}","userId":"{uuid.uuid4()}"}}').encode()
    _handle_payment_event("payment.completed", body)
    _handle_payment_event("payment.completed", body)
    with factory() as db:
        assert db.scalar(select(PaymentOutcome).where(
            PaymentOutcome.payment_id == payment_id)).status == "COMPLETED"
        assert len(db.scalars(select(PaymentOutcome)).all()) == 1


def test_actuator_and_openapi_endpoints(client: TestClient):
    r_health = client.get("/actuator/health")
    assert r_health.status_code == 200
    assert r_health.json()["status"] == "UP"

    r_info = client.get("/actuator/info")
    assert r_info.status_code == 200
    assert r_info.json()["app"]["name"] == "fraud-service"
    assert r_info.json()["app"]["version"] == "1.0.0"

    r_metrics = client.get("/actuator/metrics")
    assert r_metrics.status_code == 200
    assert "names" in r_metrics.json()

    r_docs = client.get("/v3/api-docs")
    assert r_docs.status_code == 200
    openapi = r_docs.json()
    assert "/internal/fraud/checks" in openapi["paths"]
    assert "/api/admin/fraud/alerts" in openapi["paths"]
    assert "/api/admin/fraud/alerts/{id}/decision" in openapi["paths"]

    r_swagger = client.get("/swagger-ui.html")
    assert r_swagger.status_code == 200
