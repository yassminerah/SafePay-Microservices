from typing import List, Optional
from uuid import UUID

from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session

from app.database import get_db
from app.auth import require_fraud_analyst
from app.models.enums import AlertStatus
from app.schemas.fraud import (
    AlertDecisionRequest,
    FraudAlertResponse,
    FraudCheckResponse,
    FraudDecisionHistoryResponse,
)
from app.services.fraud_alert_service import FraudAlertService
from app.services.fraud_check_service import FraudCheckService

# API de l'analyste fraude (routee par la Gateway : /api/admin/fraud/**).
router = APIRouter(
    prefix="/api/admin/fraud",
    tags=["Fraude - analyste"],
    dependencies=[Depends(require_fraud_analyst)],
)


@router.get("/alerts/{id}/history", response_model=List[FraudDecisionHistoryResponse],
            summary="Consulter les decisions historisees de l'alerte")
def history(id: UUID, db: Session = Depends(get_db)) -> List[FraudDecisionHistoryResponse]:
    return FraudAlertService(db).history(id)


@router.get(
    "/checks/{id}",
    response_model=FraudCheckResponse,
    summary="Consulter une verification anti-fraude",
    responses={
        200: {"description": "Verification trouvee"},
        404: {"description": "Verification introuvable"},
    },
)
def get_check(
    id: UUID,
    db: Session = Depends(get_db),
) -> FraudCheckResponse:
    return FraudCheckService(db).get_by_id(id)


@router.get(
    "/alerts",
    response_model=List[FraudAlertResponse],
    summary="Lister les alertes (filtre optionnel par statut)",
    responses={
        200: {"description": "Liste des alertes"},
        400: {"description": "Statut invalide"},
    },
)
def list_alerts(
    status: Optional[AlertStatus] = Query(default=None),
    db: Session = Depends(get_db),
) -> List[FraudAlertResponse]:
    return FraudAlertService(db).list(status)


@router.get(
    "/alerts/{id}",
    response_model=FraudAlertResponse,
    summary="Consulter une alerte",
    responses={
        200: {"description": "Alerte trouvee"},
        404: {"description": "Alerte introuvable"},
    },
)
def get_alert(
    id: UUID,
    db: Session = Depends(get_db),
) -> FraudAlertResponse:
    return FraudAlertService(db).get_by_id(id)


@router.patch(
    "/alerts/{id}/decision",
    response_model=FraudAlertResponse,
    summary="Approuver ou rejeter une transaction signalee",
    responses={
        200: {"description": "Decision enregistree, alerte RESOLVED"},
        400: {"description": "Decision invalide"},
        401: {"description": "JWT absent ou invalide"},
        403: {"description": "Role FRAUD_ANALYST requis"},
        404: {"description": "Alerte introuvable"},
        409: {"description": "Alerte deja RESOLVED"},
    },
)
def decide(
    id: UUID,
    request: AlertDecisionRequest,
    reviewer_id: UUID = Depends(require_fraud_analyst),
    db: Session = Depends(get_db),
) -> FraudAlertResponse:
    return FraudAlertService(db).decide(id, request, reviewer_id)
