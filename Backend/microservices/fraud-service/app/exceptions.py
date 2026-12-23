from datetime import datetime, timezone
from http import HTTPStatus
from typing import Any, Dict, Optional

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from sqlalchemy.exc import IntegrityError
from starlette.exceptions import HTTPException as StarletteHTTPException


class ResourceNotFoundException(Exception):
    def __init__(self, message: str):
        super().__init__(message)
        self.message = message


class ConflictException(Exception):
    def __init__(self, message: str):
        super().__init__(message)
        self.message = message


class UnauthorizedException(Exception):
    def __init__(self, message: str):
        super().__init__(message)
        self.message = message


def _build_error_response(
    status_code: int, message: str, details: Optional[Any] = None
) -> JSONResponse:
    reason = HTTPStatus(status_code).phrase
    body: Dict[str, Any] = {
        "timestamp": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z"),
        "status": status_code,
        "error": reason,
        "message": message,
    }
    if details is not None:
        body["details"] = details
    return JSONResponse(status_code=status_code, content=body)


def register_exception_handlers(app: FastAPI) -> None:
    """Codes d'erreur harmonises avec les contrats du rapport : 400, 401, 404, 409."""

    @app.exception_handler(ResourceNotFoundException)
    async def not_found_handler(
        request: Request, exc: ResourceNotFoundException
    ) -> JSONResponse:
        return _build_error_response(404, exc.message)

    @app.exception_handler(ConflictException)
    async def conflict_handler(
        request: Request, exc: ConflictException
    ) -> JSONResponse:
        return _build_error_response(409, exc.message)

    @app.exception_handler(IntegrityError)
    async def integrity_handler(
        request: Request, exc: IntegrityError
    ) -> JSONResponse:
        return _build_error_response(
            409, "Violation d'une contrainte d'unicite (doublon)"
        )

    @app.exception_handler(UnauthorizedException)
    async def unauthorized_handler(
        request: Request, exc: UnauthorizedException
    ) -> JSONResponse:
        return _build_error_response(401, exc.message)

    @app.exception_handler(RequestValidationError)
    async def validation_handler(
        request: Request, exc: RequestValidationError
    ) -> JSONResponse:
        errors = exc.errors()
        # Check if it's a JSON decode error
        for err in errors:
            if err.get("type") == "json_invalid":
                return _build_error_response(
                    400,
                    "Corps de requete illisible ou valeur d'enumeration invalide",
                )

        # Check if it's a path/query/header parameter type mismatch
        non_body_locs = {"path", "query", "header"}
        for err in errors:
            loc = err.get("loc", ())
            if loc and loc[0] in non_body_locs:
                param_name = loc[-1] if len(loc) > 1 else loc[0]
                return _build_error_response(
                    400, f"Valeur invalide pour '{param_name}'"
                )

        fields: Dict[str, str] = {}
        for err in errors:
            loc = err.get("loc", ())
            field_name = ".".join(str(part) for part in loc if part != "body")
            if not field_name:
                field_name = "body"
            fields[field_name] = err.get("msg", "Valeur invalide")
        return _build_error_response(400, "Donnees invalides", fields)

    @app.exception_handler(StarletteHTTPException)
    async def http_exception_handler(
        request: Request, exc: StarletteHTTPException
    ) -> JSONResponse:
        return _build_error_response(exc.status_code, str(exc.detail))
