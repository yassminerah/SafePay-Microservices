import json
import logging
import threading
import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Any, Dict, Tuple

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.config import settings
from app.database import SessionLocal
from app.models.entities import OutboxEvent, PaymentOutcome

logger = logging.getLogger(__name__)


def _json_default(value: Any) -> Any:
    if isinstance(value, uuid.UUID):
        return str(value)
    if isinstance(value, Decimal):
        return float(value)
    if isinstance(value, datetime):
        return value.isoformat()
    raise TypeError(f"Object of type {type(value).__name__} is not JSON serializable")


def add_event(db: Session, routing_key: str, payload: Dict[str, Any]) -> OutboxEvent:
    """Enregistre un evenement dans l'outbox transactionnelle (meme transaction SQL)."""
    event_id = uuid.uuid4()
    body = {"eventId": str(event_id), "type": routing_key, **payload}
    event = OutboxEvent(
        id=event_id,
        routing_key=routing_key,
        payload=json.dumps(body, default=_json_default),
    )
    db.add(event)
    return event


def _handle_payment_event(routing_key: str, raw_body: bytes) -> None:
    data = json.loads(raw_body.decode("utf-8"))
    payment_id = uuid.UUID(str(data["paymentId"]))
    user_id = uuid.UUID(str(data["userId"]))
    status = {
        "payment.completed": "COMPLETED",
        "payment.failed": "FAILED",
        "payment.rejected": "REJECTED",
        "payment.cancelled": "CANCELLED",
    }[routing_key]

    with SessionLocal() as db:
        existing = db.get(PaymentOutcome, payment_id)
        if existing is not None:
            if existing.status != status:
                logger.error("Conflicting terminal outcome for payment %s: %s then %s",
                             payment_id, existing.status, status)
            return
        db.add(PaymentOutcome(payment_id=payment_id, user_id=user_id, status=status))
        db.commit()
        logger.info("Payment outcome recorded | payment=%s status=%s", payment_id, status)


def _publish_pending(channel) -> None:
    with SessionLocal() as db:
        stmt = (
            select(OutboxEvent)
            .where(OutboxEvent.sent_at.is_(None))
            .order_by(OutboxEvent.created_at.asc())
            .limit(50)
        )
        pending = list(db.execute(stmt).scalars().all())
        for event in pending:
            import pika

            channel.basic_publish(
                exchange=settings.safepay_events_exchange,
                routing_key=event.routing_key,
                body=event.payload.encode("utf-8"),
                properties=pika.BasicProperties(
                    content_type="application/json",
                    delivery_mode=2,
                    message_id=str(event.id),
                ),
            )
            event.sent_at = datetime.now(timezone.utc)
            db.commit()
            logger.info("Outbox event published | key=%s id=%s", event.routing_key, event.id)


def _messaging_loop(stop: threading.Event) -> None:
    if not settings.rabbitmq_enabled:
        logger.info("RabbitMQ messaging disabled for fraud-service")
        return

    try:
        import pika
    except ImportError:
        logger.warning("pika not installed; RabbitMQ messaging disabled for fraud-service")
        return

    while not stop.is_set():
        connection = None
        try:
            credentials = pika.PlainCredentials(
                settings.spring_rabbitmq_username,
                settings.spring_rabbitmq_password,
            )
            params = pika.ConnectionParameters(
                host=settings.spring_rabbitmq_host,
                port=settings.spring_rabbitmq_port,
                credentials=credentials,
                heartbeat=30,
                blocked_connection_timeout=10,
            )
            connection = pika.BlockingConnection(params)
            channel = connection.channel()
            channel.confirm_delivery()

            channel.exchange_declare(
                exchange=settings.safepay_events_exchange,
                exchange_type="topic",
                durable=True,
            )
            dead_queue = settings.safepay_fraud_payment_queue + ".dead"
            channel.queue_declare(queue=dead_queue, durable=True)
            channel.queue_declare(queue=settings.safepay_fraud_payment_queue, durable=True)
            for key in ("payment.completed", "payment.failed", "payment.rejected", "payment.cancelled"):
                channel.queue_bind(
                    queue=settings.safepay_fraud_payment_queue,
                    exchange=settings.safepay_events_exchange,
                    routing_key=key,
                )

            def _on_message(ch, method, _properties, body):
                try:
                    _handle_payment_event(method.routing_key, body)
                    ch.basic_ack(delivery_tag=method.delivery_tag)
                except Exception as exc:
                    logger.warning("Failed to process payment event (%s): %s", method.routing_key, exc)
                    try:
                        import pika
                        ch.basic_publish(exchange="", routing_key=dead_queue, body=body,
                                         properties=pika.BasicProperties(content_type="application/json",
                                            delivery_mode=2,
                                            headers={"original-routing-key": method.routing_key}))
                        ch.basic_ack(delivery_tag=method.delivery_tag)
                    except Exception:
                        ch.basic_nack(delivery_tag=method.delivery_tag, requeue=True)

            channel.basic_consume(
                queue=settings.safepay_fraud_payment_queue,
                on_message_callback=_on_message,
                auto_ack=False,
            )
            logger.info("RabbitMQ connected for fraud-service (exchange=%s)", settings.safepay_events_exchange)

            while not stop.is_set():
                connection.process_data_events(time_limit=settings.safepay_outbox_poll_seconds)
                _publish_pending(channel)
        except Exception as exc:
            logger.warning("RabbitMQ unavailable in fraud-service (%s); retrying in 5s", exc)
            stop.wait(5.0)
        finally:
            if connection is not None and connection.is_open:
                try:
                    connection.close()
                except Exception:
                    pass


def start_messaging() -> Tuple[threading.Event, threading.Thread]:
    stop = threading.Event()
    thread = threading.Thread(target=_messaging_loop, args=(stop,), name="fraud-rabbitmq", daemon=True)
    thread.start()
    return stop, thread
