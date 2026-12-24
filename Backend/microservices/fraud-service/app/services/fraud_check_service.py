import json
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from typing import List, Optional
from uuid import UUID

from sqlalchemy.orm import Session

from app.clients import is_user_eligible
from app.config import settings
from app.messaging import add_event
from app.exceptions import ConflictException, ResourceNotFoundException
from app.models.entities import FraudAlert, FraudCheck
from app.models.enums import AlertStatus, FraudVerdict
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
        if self.checks.exists_by_payment_id(req.paymentId):
            raise ConflictException(
                f"Une verification existe deja pour le paiement {req.paymentId}"
            )

        rules: List[str] = []
        score = 0

        # Regle 1 : montant
        if req.amount >= self.rejected_amount:
            rules.append("AMOUNT_VERY_HIGH")
            score += self.WEIGHT_AMOUNT_VERY_HIGH
        elif req.amount >= self.suspicious_amount:
            rules.append("AMOUNT_HIGH")
            score += self.WEIGHT_AMOUNT_HIGH

        # Regle 2 : frequence (nombre de verifications recentes du meme utilisateur)
        since = datetime.now(timezone.utc) - timedelta(minutes=self.window_minutes)
        recent = self.checks.count_by_user_id_and_checked_at_after(req.userId, since)
        if recent >= self.max_checks:
            rules.append("HIGH_FREQUENCY")
            score += self.WEIGHT_HIGH_FREQUENCY

        # Regle 3 : pays different du pays d'origine (si le pays est fourni)
        if (
            req.country is not None
            and req.country.strip() != ""
            and req.country.lower() != self.home_country.lower()
        ):
            rules.append("FOREIGN_COUNTRY")
            score += self.WEIGHT_FOREIGN_COUNTRY

        # Regle 4 : compte non eligible selon User Service (appel synchrone optionnel)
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
        saved = self.checks.save(check)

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
