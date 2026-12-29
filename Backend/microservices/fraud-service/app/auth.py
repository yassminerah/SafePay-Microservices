"""Validation des JWT Keycloak pour les routes de revue fraude."""

from uuid import UUID

import jwt
from fastapi import Depends, HTTPException
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from jwt import PyJWKClient
from jwt.exceptions import PyJWKClientConnectionError, PyJWTError

from app.config import settings


bearer = HTTPBearer(auto_error=False)
jwks = PyJWKClient(settings.keycloak_jwks_url)


def _require_role(role: str, credentials: HTTPAuthorizationCredentials | None) -> UUID:
    if credentials is None:
        raise HTTPException(status_code=401, detail="Jeton Bearer requis")
    try:
        signing_key = jwks.get_signing_key_from_jwt(credentials.credentials)
        claims = jwt.decode(
            credentials.credentials,
            signing_key.key,
            algorithms=["RS256"],
            issuer=settings.keycloak_issuer,
            options={"verify_aud": False, "require": ["exp", "iat", "iss", "sub"]},
        )
    except PyJWKClientConnectionError as exc:
        raise HTTPException(status_code=503, detail="Cles Keycloak indisponibles") from exc
    except PyJWTError as exc:
        raise HTTPException(status_code=401, detail="Jeton Bearer invalide") from exc

    resources = claims.get("resource_access")
    user_service = resources.get("user-service") if isinstance(resources, dict) else None
    roles = user_service.get("roles") if isinstance(user_service, dict) else None
    if not isinstance(roles, list):
        roles = []
    realm_access = claims.get("realm_access")
    if isinstance(realm_access, dict) and isinstance(realm_access.get("roles"), list):
        roles = roles + realm_access["roles"]
    if role not in roles:
        raise HTTPException(status_code=403, detail=f"Role {role} requis")
    try:
        return UUID(claims["sub"])
    except (ValueError, TypeError) as exc:
        raise HTTPException(status_code=401, detail="Sujet JWT invalide") from exc


def require_fraud_analyst(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer),
) -> UUID:
    return _require_role("FRAUD_ANALYST", credentials)


def require_service(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer),
) -> UUID:
    return _require_role("SERVICE", credentials)


def require_client(credentials: HTTPAuthorizationCredentials | None = Depends(bearer)) -> UUID:
    return _require_role("CLIENT", credentials)
