from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.database import get_db
from app.auth import require_service
from app.schemas.fraud import FraudCheckRequest, FraudCheckResponse
from app.services.fraud_check_service import FraudCheckService

# Endpoint INTERNE appele par Payment. Non route par la Gateway (/internal/** n'est jamais expose).
router = APIRouter(
    prefix="/internal/fraud",
    tags=["Interne"],
    dependencies=[Depends(require_service)],
)


@router.post(
    "/checks",
    response_model=FraudCheckResponse,
    summary="Evaluer une transaction : verdict APPROVED, SUSPICIOUS ou REJECTED",
    responses={
        200: {"description": "Verdict calcule"},
        400: {"description": "Donnees invalides"},
        409: {"description": "Une verification existe deja pour ce paiement"},
    },
)
def check(
    request: FraudCheckRequest,
    db: Session = Depends(get_db),
) -> FraudCheckResponse:
    return FraudCheckService(db).evaluate(request)
