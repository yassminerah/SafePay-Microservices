from fastapi import APIRouter, Depends, Header
from sqlalchemy import select
from sqlalchemy.orm import Session
from app.auth import require_client
from app.clients import current_user_id
from app.database import get_db
from app.models.entities import FraudAlert, FraudCheck
from app.schemas.fraud import ClientAlertResponse

router = APIRouter(prefix="/api/fraud", tags=["Fraude - client"])


@router.get("/alerts/me", response_model=list[ClientAlertResponse])
def my_alerts(authorization: str = Header(...), _subject=Depends(require_client),
              db: Session = Depends(get_db)) -> list[ClientAlertResponse]:
    user_id = current_user_id(authorization)
    rows = db.execute(select(FraudAlert, FraudCheck.payment_id).join(FraudCheck, FraudAlert.fraud_check_id == FraudCheck.id)
                      .where(FraudCheck.user_id == user_id)
                      .order_by(FraudAlert.created_at.desc())).all()
    return [ClientAlertResponse(id=alert.id, paymentId=payment_id, status=alert.status,
                                decision=alert.decision, createdAt=alert.created_at)
            for alert, payment_id in rows]
