from typing import List, Optional
from uuid import UUID

from fastapi import APIRouter, Depends, Header, Query
from sqlalchemy.orm import Session

from app.database import get_db
from app.exceptions import UnauthorizedException
from app.models.enums import AlertStatus
from app.schemas.fraud import (
    AlertDecisionRequest,
    FraudAlertResponse,
    FraudCheckResponse,
)
from app.services.fraud_alert_service import FraudAlertService
from app.services.fraud_check_service import FraudCheckService

# API de l'analyste fraude (routee par la Gateway : /api/admin/fraud/**).
# TEMPORAIRE : avant Keycloak, l'analyste est identifie par l'en-tete X-User-Id (absent -> 401).
# Le controle du role FRAUD_ANALYST (403) viendra avec les JWT.
router = APIRouter(
    prefix="/api/admin/fraud",
    tags=["Fraude - analyste"],
)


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
        401: {"description": "En-tete X-User-Id absent"},
        404: {"description": "Alerte introuvable"},
        409: {"description": "Alerte deja RESOLVED"},
    },
)
def decide(
    id: UUID,
    request: AlertDecisionRequest,
    reviewer_id: Optional[UUID] = Header(
        default=None,
        alias="X-User-Id",
        description="Id de l'analyste (temporaire, avant Keycloak)",
    ),
    db: Session = Depends(get_db),
) -> FraudAlertResponse:
    if reviewer_id is None:
        raise UnauthorizedException(
            "Authentification requise : en-tete X-User-Id absent"
        )
    return FraudAlertService(db).decide(id, request, reviewer_id)
