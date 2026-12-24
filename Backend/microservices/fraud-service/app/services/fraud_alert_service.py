from datetime import datetime, timezone
from typing import List, Optional
from uuid import UUID

from sqlalchemy.orm import Session

from app.messaging import add_event
from app.exceptions import ConflictException, ResourceNotFoundException
from app.models.entities import FraudAlert, FraudCheck
from app.models.enums import AlertStatus
from app.repositories.fraud_alert_repository import FraudAlertRepository
from app.schemas.fraud import AlertDecisionRequest, FraudAlertResponse


class FraudAlertService:
    def __init__(self, db: Session):
        self.db = db
        self.repository = FraudAlertRepository(db)

    def list(self, status: Optional[AlertStatus] = None) -> List[FraudAlertResponse]:
        found = (
            self.repository.find_all_by_order_by_created_at_desc()
            if status is None
            else self.repository.find_by_status_order_by_created_at_desc(status)
        )
        return [FraudAlertResponse.from_entity(a) for a in found]

    def get_by_id(self, alert_id: UUID) -> FraudAlertResponse:
        return FraudAlertResponse.from_entity(self._find(alert_id))

    def decide(
        self, alert_id: UUID, req: AlertDecisionRequest, reviewer_id: UUID
    ) -> FraudAlertResponse:
        """Revue humaine : une alerte deja RESOLVED ne peut plus etre modifiee (409)."""
        alert = self._find(alert_id)
        if alert.status == AlertStatus.RESOLVED:
            decision_val = alert.decision.value if alert.decision else None
            raise ConflictException(
                f"L'alerte est deja RESOLVED : decision {decision_val}"
            )
        alert.decision = req.decision
        alert.reason = req.reason
        alert.reviewed_by = reviewer_id
        alert.reviewed_at = datetime.now(timezone.utc)
        alert.status = AlertStatus.RESOLVED
        saved = self.repository.save(alert)
        check = self.db.get(FraudCheck, saved.fraud_check_id)
        add_event(self.db, "fraud.review.completed", {
            "paymentId": check.payment_id, "decision": saved.decision.value,
        })
        self.db.commit()
        return FraudAlertResponse.from_entity(saved)

    def _find(self, alert_id: UUID) -> FraudAlert:
        alert = self.repository.find_by_id(alert_id)
        if alert is None:
            raise ResourceNotFoundException(f"Alerte introuvable : {alert_id}")
        return alert
