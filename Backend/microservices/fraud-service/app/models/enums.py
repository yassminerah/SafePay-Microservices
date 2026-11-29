from enum import Enum


class AlertStatus(str, Enum):
    OPEN = "OPEN"
    UNDER_REVIEW = "UNDER_REVIEW"
    RESOLVED = "RESOLVED"


class FraudVerdict(str, Enum):
    APPROVED = "APPROVED"
    SUSPICIOUS = "SUSPICIOUS"
    REJECTED = "REJECTED"


class ReviewDecision(str, Enum):
    APPROVED = "APPROVED"
    REJECTED = "REJECTED"
