import json
from statistics import median
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from typing import List, Optional
from uuid import UUID

from sqlalchemy.orm import Session
from sqlalchemy import select, func
from sqlalchemy.exc import IntegrityError

from app.clients import is_user_eligible
from app.config import settings
from app.messaging import add_event
from app.exceptions import ConflictException, ResourceNotFoundException
from app.models.entities import FraudAlert, FraudCheck, FraudContext, KnownDevice
from app.models.enums import AlertStatus, FraudVerdict, ReviewDecision
from sqlalchemy import or_
from app.repositories.fraud_alert_repository import FraudAlertRepository
from app.repositories.fraud_check_repository import FraudCheckRepository
from app.schemas.fraud import FraudCheckRequest, FraudCheckResponse


class FraudCheckService:
    """
    Moteur de detection : regles initiales sur le montant, la frequence et le pays (rapport 4.9).
    Score = somme des poids des regles declenchees (plafonne a 100).
    Verdict : score >= seuil "rejected" -> REJECTED ; >= seuil "suspicious" -> SUSPICIOUS (alerte OPEN) ; sinon APPROVED.
    """

    WEIGHT_AMOUNT_HIGH = 40
    WEIGHT_AMOUNT_VERY_HIGH = 80
    WEIGHT_HIGH_FREQUENCY = 30
    WEIGHT_FOREIGN_COUNTRY = 20
    WEIGHT_NEW_DEVICE = 40
    WEIGHT_NEW_COUNTRY = 20
    WEIGHT_UNUSUAL_AMOUNT = 40
    WEIGHT_REPETITIVE_OPERATION = 40
    WEIGHT_ACCOUNT_NOT_ELIGIBLE = 80

    def __init__(
        self,
        db: Session,
        suspicious_amount: Decimal = settings.safepay_fraud_amount_suspicious,
        rejected_amount: Decimal = settings.safepay_fraud_amount_rejected,
        max_checks: int = settings.safepay_fraud_frequency_max_checks,
        window_minutes: int = settings.safepay_fraud_frequency_window_minutes,
        home_country: str = settings.safepay_fraud_home_country,
        suspicious_score: int = settings.safepay_fraud_score_suspicious,
        rejected_score: int = settings.safepay_fraud_score_rejected,
    ):
        self.db = db
        self.checks = FraudCheckRepository(db)
        self.alerts = FraudAlertRepository(db)
        self.suspicious_amount = suspicious_amount
        self.rejected_amount = rejected_amount
        self.max_checks = max_checks
        self.window_minutes = window_minutes
        self.home_country = home_country
        self.suspicious_score = suspicious_score
        self.rejected_score = rejected_score

    def evaluate(self, req: FraudCheckRequest) -> FraudCheckResponse:
        """Appele par Payment (POST /internal/fraud/checks) avant tout mouvement de fonds."""
        existing = self.checks.find_by_payment_id(req.paymentId)
        if existing is not None:
            context = self.db.get(FraudContext, req.paymentId)
            if (existing.user_id != req.userId or existing.amount != req.amount
                    or (context is not None and (
                        context.currency != req.currency
                        or context.destination_wallet_id != req.destinationWalletId
                        or context.country != req.country
                        or context.device_id != req.deviceId))):
                raise ConflictException("paymentId deja utilise pour une autre operation")
            return self.get_by_id(existing.id)

        rules: List[str] = []
        score = 0

        # Regle 1 : montant
        suspicious_amount, rejected_amount = {
            "TND": (self.suspicious_amount, self.rejected_amount),
            "EUR": (settings.safepay_fraud_amount_suspicious_eur,
                    settings.safepay_fraud_amount_rejected_eur),
            "USD": (settings.safepay_fraud_amount_suspicious_usd,
                    settings.safepay_fraud_amount_rejected_usd),
        }[req.currency]
        if req.amount >= rejected_amount:
            rules.append("AMOUNT_VERY_HIGH")
            score += self.WEIGHT_AMOUNT_VERY_HIGH
        elif req.amount >= suspicious_amount:
            rules.append("AMOUNT_HIGH")
            score += self.WEIGHT_AMOUNT_HIGH

        # Regle 2 : frequence (nombre de verifications recentes du meme utilisateur)
        since = datetime.now(timezone.utc) - timedelta(minutes=self.window_minutes)
        recent = self.checks.count_by_user_id_and_checked_at_after(req.userId, since)
        if recent >= self.max_checks:
            rules.append("HIGH_FREQUENCY")
            score += self.WEIGHT_HIGH_FREQUENCY

        history = self.db.execute(
            select(FraudContext.amount).join(FraudCheck, FraudContext.payment_id == FraudCheck.payment_id)
            .where(FraudContext.user_id == req.userId,
                   FraudContext.currency == req.currency,
                   FraudContext.checked_at > datetime.now(timezone.utc) - timedelta(days=30),
                   FraudCheck.verdict == FraudVerdict.APPROVED)
            .order_by(FraudContext.checked_at.desc()).limit(20)
        ).scalars().all()
        if len(history) >= 3 and req.amount >= max(Decimal(str(median(history))) * 3,
                                                     suspicious_amount / 4):
            rules.append("UNUSUAL_AMOUNT")
            score += self.WEIGHT_UNUSUAL_AMOUNT

        if req.destinationWalletId is not None:
            repeat_count = self.db.scalar(select(func.count()).select_from(FraudContext).where(
                FraudContext.user_id == req.userId,
                FraudContext.destination_wallet_id == req.destinationWalletId,
                FraudContext.currency == req.currency,
                FraudContext.amount == req.amount,
                FraudContext.checked_at > datetime.now(timezone.utc) - timedelta(minutes=2))) or 0
            if repeat_count >= 2:
                rules.append("REPETITIVE_OPERATION")
                score += self.WEIGHT_REPETITIVE_OPERATION

        # Regle 3 : pays different du pays d'origine (si le pays est fourni)
        if (
            req.country is not None
            and req.country.strip() != ""
            and req.country.lower() != self.home_country.lower()
        ):
            rules.append("FOREIGN_COUNTRY")
            score += self.WEIGHT_FOREIGN_COUNTRY

        if req.country:
            known_countries = set(self.db.execute(select(FraudContext.country).join(
                FraudCheck, FraudContext.payment_id == FraudCheck.payment_id)
                .outerjoin(FraudAlert, FraudAlert.fraud_check_id == FraudCheck.id).where(
                FraudContext.user_id == req.userId, FraudContext.country.is_not(None),
                or_(FraudCheck.verdict == FraudVerdict.APPROVED,
                    FraudAlert.decision == ReviewDecision.APPROVED))).scalars().all())
            if known_countries and req.country not in known_countries:
                rules.append("NEW_COUNTRY")
                score += self.WEIGHT_NEW_COUNTRY

        known = None
        if req.deviceId:
            known_count = self.db.scalar(select(func.count()).select_from(KnownDevice)
                                         .where(KnownDevice.user_id == req.userId)) or 0
            known = self.db.scalar(select(KnownDevice).where(
                KnownDevice.user_id == req.userId, KnownDevice.device_id == req.deviceId))
            if known_count > 0 and known is None:
                rules.append("NEW_DEVICE")
                score += self.WEIGHT_NEW_DEVICE

        # Regle 4 : compte non eligible selon User Service (controle obligatoire)
        if is_user_eligible(req.userId) is False:
            rules.append("ACCOUNT_NOT_ELIGIBLE")
            score += self.WEIGHT_ACCOUNT_NOT_ELIGIBLE

        score = min(score, 100)
        if score >= self.rejected_score:
            verdict = FraudVerdict.REJECTED
        elif score >= self.suspicious_score:
            verdict = FraudVerdict.SUSPICIOUS
        else:
            verdict = FraudVerdict.APPROVED

        check = FraudCheck(
            payment_id=req.paymentId,
            user_id=req.userId,
            amount=req.amount,
            risk_score=Decimal(score).quantize(Decimal("0.01")),
            verdict=verdict,
            rules_triggered=json.dumps(rules),
        )
        try:
            saved = self.checks.save(check)
        except IntegrityError:
            self.db.rollback()
            concurrent = self.checks.find_by_payment_id(req.paymentId)
            if concurrent is None:
                raise
            return self.evaluate(req)
        self.db.add(FraudContext(payment_id=req.paymentId, user_id=req.userId,
                                 amount=req.amount, currency=req.currency,
                                 country=req.country, device_id=req.deviceId,
                                 destination_wallet_id=req.destinationWalletId))
        if req.deviceId and verdict == FraudVerdict.APPROVED and known is None:
            self.db.add(KnownDevice(user_id=req.userId, device_id=req.deviceId))

        # SUSPICIOUS => une alerte OPEN est creee ; Payment garde PENDING_REVIEW sans debit.
        alert_id: Optional[UUID] = None
        if verdict == FraudVerdict.SUSPICIOUS:
            alert = FraudAlert(
                fraud_check_id=saved.id,
                alert_type="SCORE_THRESHOLD" if not rules else rules[0],
                status=AlertStatus.OPEN,
            )
            alert_id = self.alerts.save(alert).id
            add_event(self.db, "fraud.alert.created", {
                "alertId": alert_id, "paymentId": saved.payment_id,
                "userId": saved.user_id, "riskScore": saved.risk_score,
            })

        self.db.commit()
        return self._to_response(saved, alert_id)

    def get_by_id(self, check_id: UUID) -> FraudCheckResponse:
        check = self.checks.find_by_id(check_id)
        if check is None:
            raise ResourceNotFoundException(f"Verification introuvable : {check_id}")
        alert = self.alerts.find_first_by_fraud_check_id_order_by_created_at_asc(
            check_id
        )
        alert_id = alert.id if alert is not None else None
        return self._to_response(check, alert_id)

    def _to_response(
        self, c: FraudCheck, alert_id: Optional[UUID]
    ) -> FraudCheckResponse:
        return FraudCheckResponse(
            id=c.id,
            paymentId=c.payment_id,
            userId=c.user_id,
            amount=c.amount,
            riskScore=c.risk_score,
            verdict=c.verdict,
            rulesTriggered=json.loads(c.rules_triggered),
            alertId=alert_id,
            checkedAt=c.checked_at,
        )
