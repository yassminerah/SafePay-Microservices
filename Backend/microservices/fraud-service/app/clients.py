import logging
from typing import Optional
from uuid import UUID

import httpx

from app.config import settings

logger = logging.getLogger(__name__)


def is_user_eligible(user_id: UUID) -> Optional[bool]:
    """
    Appel synchrone optionnel vers User Service (GET /internal/users/{id}/eligibility).
    Retourne True/False si User Service repond 200, sinon None (mode degrade sans bloquer).
    """
    url = f"{settings.user_service_url.rstrip('/')}/internal/users/{user_id}/eligibility"
    try:
        response = httpx.get(url, timeout=settings.user_service_timeout_seconds)
        if response.status_code == 200:
            data = response.json()
            eligible = data.get("eligible")
            if isinstance(eligible, bool):
                return eligible
        logger.debug("User eligibility check returned HTTP %s for %s", response.status_code, user_id)
    except Exception as exc:
        logger.debug("User Service unavailable for eligibility check (%s): %s", user_id, exc)
    return None
