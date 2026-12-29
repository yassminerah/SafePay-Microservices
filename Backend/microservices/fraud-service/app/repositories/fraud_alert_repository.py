from typing import List, Optional
from uuid import UUID

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.entities import FraudAlert
from app.models.enums import AlertStatus


class FraudAlertRepository:
    def __init__(self, db: Session):
        self.db = db

    def find_all_by_order_by_created_at_desc(self) -> List[FraudAlert]:
        stmt = select(FraudAlert).order_by(FraudAlert.created_at.desc())
        return list(self.db.execute(stmt).scalars().all())

    def find_by_status_order_by_created_at_desc(
        self, status: AlertStatus
    ) -> List[FraudAlert]:
        stmt = (
            select(FraudAlert)
            .where(FraudAlert.status == status)
            .order_by(FraudAlert.created_at.desc())
        )
        return list(self.db.execute(stmt).scalars().all())

    def find_first_by_fraud_check_id_order_by_created_at_asc(
        self, fraud_check_id: UUID
    ) -> Optional[FraudAlert]:
        stmt = (
            select(FraudAlert)
            .where(FraudAlert.fraud_check_id == fraud_check_id)
            .order_by(FraudAlert.created_at.asc())
            .limit(1)
        )
        return self.db.execute(stmt).scalars().first()

    def find_by_id(self, alert_id: UUID, *, for_update: bool = False) -> Optional[FraudAlert]:
        if for_update:
            stmt = select(FraudAlert).where(FraudAlert.id == alert_id).with_for_update()
            return self.db.execute(stmt.execution_options(populate_existing=True)).scalars().first()
        return self.db.get(FraudAlert, alert_id)

    def save(self, alert: FraudAlert) -> FraudAlert:
        self.db.add(alert)
        self.db.flush()
        self.db.refresh(alert)
        return alert
