from datetime import datetime
from typing import Optional
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.models.entities import FraudCheck


class FraudCheckRepository:
    def __init__(self, db: Session):
        self.db = db

    def exists_by_payment_id(self, payment_id: UUID) -> bool:
        stmt = select(FraudCheck.id).where(FraudCheck.payment_id == payment_id).limit(1)
        return self.db.execute(stmt).first() is not None

    def find_by_payment_id(self, payment_id: UUID) -> Optional[FraudCheck]:
        return self.db.scalar(select(FraudCheck).where(FraudCheck.payment_id == payment_id))

    def count_by_user_id_and_checked_at_after(
        self, user_id: UUID, since: datetime
    ) -> int:
        stmt = (
            select(func.count())
            .select_from(FraudCheck)
            .where(FraudCheck.user_id == user_id, FraudCheck.checked_at > since)
        )
        result = self.db.execute(stmt).scalar_one()
        return int(result)

    def find_by_id(self, check_id: UUID) -> Optional[FraudCheck]:
        return self.db.get(FraudCheck, check_id)

    def save(self, check: FraudCheck) -> FraudCheck:
        self.db.add(check)
        self.db.flush()
        self.db.refresh(check)
        return check
