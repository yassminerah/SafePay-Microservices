import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Optional

from sqlalchemy import DateTime, Enum as SAEnum, Numeric, String, Uuid
from sqlalchemy.orm import Mapped, mapped_column

from app.database import Base
from app.models.enums import AlertStatus, FraudVerdict, ReviewDecision


class FraudCheck(Base):
    """
    Verification anti-fraude d'une transaction (rapport, figure 10).
    paymentId et userId sont des references logiques vers Payment et User (pas de cle etrangere SQL).
    """

    __tablename__ = "fraud_checks"

    id: Mapped[uuid.UUID] = mapped_column(
        Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    payment_id: Mapped[uuid.UUID] = mapped_column(
        Uuid(as_uuid=True), nullable=False, unique=True
    )
    user_id: Mapped[uuid.UUID] = mapped_column(
        Uuid(as_uuid=True), nullable=False
    )
    amount: Mapped[Decimal] = mapped_column(
        Numeric(19, 2), nullable=False
    )
    risk_score: Mapped[Decimal] = mapped_column(
        Numeric(5, 2), nullable=False
    )
    verdict: Mapped[FraudVerdict] = mapped_column(
        SAEnum(FraudVerdict, native_enum=False, length=50), nullable=False
    )
    rules_triggered: Mapped[str] = mapped_column(
        String(2000), nullable=False, default="[]"
    )
    checked_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        nullable=False,
        default=lambda: datetime.now(timezone.utc),
    )


class FraudAlert(Base):
    """Alerte levee pour une transaction SUSPICIOUS, traitee par un analyste (rapport, figure 10)."""

    __tablename__ = "fraud_alerts"

    id: Mapped[uuid.UUID] = mapped_column(
        Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    fraud_check_id: Mapped[uuid.UUID] = mapped_column(
        Uuid(as_uuid=True), nullable=False
    )
    alert_type: Mapped[str] = mapped_column(
        String(255), nullable=False
    )
    status: Mapped[AlertStatus] = mapped_column(
        SAEnum(AlertStatus, native_enum=False, length=50),
        nullable=False,
        default=AlertStatus.OPEN,
    )
    decision: Mapped[Optional[ReviewDecision]] = mapped_column(
        SAEnum(ReviewDecision, native_enum=False, length=50), nullable=True
    )
    reason: Mapped[Optional[str]] = mapped_column(
        String(500), nullable=True
    )
    reviewed_by: Mapped[Optional[uuid.UUID]] = mapped_column(
        Uuid(as_uuid=True), nullable=True
    )
    reviewed_at: Mapped[Optional[datetime]] = mapped_column(
        DateTime(timezone=True), nullable=True
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        nullable=False,
        default=lambda: datetime.now(timezone.utc),
    )


class OutboxEvent(Base):
    """Evenement a publier, enregistre dans la meme transaction que la donnee metier."""

    __tablename__ = "outbox_events"

    id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True)
    routing_key: Mapped[str] = mapped_column(String(100), nullable=False)
    payload: Mapped[str] = mapped_column(String(1000), nullable=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )
    sent_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)


class PaymentOutcome(Base):
    """Resultat final d'un paiement, recu par payment.completed / payment.failed."""

    __tablename__ = "payment_outcomes"

    payment_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True)
    user_id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), nullable=False)
    status: Mapped[str] = mapped_column(String(20), nullable=False)
    received_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), nullable=False, default=lambda: datetime.now(timezone.utc)
    )
