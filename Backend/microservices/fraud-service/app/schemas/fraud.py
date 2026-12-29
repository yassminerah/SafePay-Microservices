from datetime import datetime
from decimal import Decimal
from typing import Annotated, List, Optional, Literal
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
    currency: Literal["TND", "EUR", "USD"] = "TND"
    destinationWalletId: Optional[UUID] = None
    country: Optional[str] = Field(
        default=None,
        description="Pays de l'operation (code ISO sur 2 lettres), optionnel",
        pattern=r"^[A-Za-z]{2}$",
        json_schema_extra={"example": "TN"},
    )
    deviceId: Optional[str] = Field(default=None, min_length=8, max_length=100,
                                    description="Identifiant stable de l'appareil du client")

    @field_validator("amount")
    @classmethod
    def validate_amount_min(cls, v: Decimal) -> Decimal:
        if v < Decimal("0.01"):
            raise ValueError("le montant doit etre positif")
        return v

    @field_validator("country")
    @classmethod
    def normalize_country(cls, v: Optional[str]) -> Optional[str]:
        return v.upper() if v is not None else None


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


class ClientAlertResponse(BaseModel):
    id: UUID
    paymentId: UUID
    status: AlertStatus
    decision: Optional[ReviewDecision] = None
    createdAt: datetime


class FraudDecisionHistoryResponse(BaseModel):
    id: UUID
    decision: ReviewDecision
    reason: Optional[str] = None
    reviewedBy: UUID
    createdAt: datetime
