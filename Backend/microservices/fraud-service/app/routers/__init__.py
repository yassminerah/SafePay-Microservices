from app.routers.actuator import router as actuator_router
from app.routers.admin_fraud import router as admin_fraud_router
from app.routers.internal_fraud import router as internal_fraud_router

__all__ = ["internal_fraud_router", "admin_fraud_router", "actuator_router"]
