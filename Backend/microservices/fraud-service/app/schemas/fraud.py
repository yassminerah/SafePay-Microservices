from datetime import datetime
from decimal import Decimal
from typing import Annotated, List, Optional
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, PlainSerializer, field_validator

from app.models.entities import FraudAlert
from app.models.enums import AlertStatus, FraudVerdict, ReviewDecision

JsonDecimal = Annotated[
    Decimal,
    PlainSerializer(lambda v: float(v), return_type=float, when_used="json"),
]


class FraudCheckRequest(BaseModel):
    """Demande d'evaluation d'une transaction (envoyee par Payment avant tout mouvement de fonds)."""

    paymentId: UUID = Field(
        ...,
        json_schema_extra={"example": "aaaaaaaa-0000-0000-0000-000000000001"},
    )
    userId: UUID = Field(
        ...,
        json_schema_extra={"example": "11111111-1111-1111-1111-111111111111"},
    )
    amount: Decimal = Field(
        ...,
        json_schema_extra={"example": "6000.00"},
    )
    country: Optional[str] = Field(
        default=None,
        description="Pays de l'operation (code ISO sur 2 lettres), optionnel",
        pattern=r"^[A-Za-z]{2}$",
        json_schema_extra={"example": "TN"},
    )

    @field_validator("amount")
    @classmethod
    def validate_amount_min(cls, v: Decimal) -> Decimal:
        if v < Decimal("0.01"):
            raise ValueError("le montant doit etre positif")
        return v


class FraudCheckResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    paymentId: UUID
    userId: UUID
    amount: JsonDecimal
    riskScore: JsonDecimal
    verdict: FraudVerdict
    rulesTriggered: List[str]
    alertId: Optional[UUID] = None
    checkedAt: datetime


class AlertDecisionRequest(BaseModel):
    """Decision de l'analyste sur une alerte."""

    decision: ReviewDecision = Field(
        ...,
        json_schema_extra={"example": "APPROVED"},
    )
    reason: Optional[str] = Field(
        default=None,
        max_length=500,
        json_schema_extra={"example": "Client connu, montant habituel"},
    )


class FraudAlertResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    fraudCheckId: UUID
    alertType: str
    status: AlertStatus
    decision: Optional[ReviewDecision] = None
    reason: Optional[str] = None
    reviewedBy: Optional[UUID] = None
    reviewedAt: Optional[datetime] = None
    createdAt: datetime

    @classmethod
    def from_entity(cls, a: FraudAlert) -> "FraudAlertResponse":
        return cls(
            id=a.id,
            fraudCheckId=a.fraud_check_id,
            alertType=a.alert_type,
            status=a.status,
            decision=a.decision,
            reason=a.reason,
            reviewedBy=a.reviewed_by,
            reviewedAt=a.reviewed_at,
            createdAt=a.created_at,
        )
