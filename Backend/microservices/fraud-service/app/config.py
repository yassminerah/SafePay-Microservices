import os
from decimal import Decimal
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    # Application
    spring_application_name: str = "fraud-service"
    server_port: int = 8085

    # Eureka
    eureka_client_service_url_defaultzone: str = "http://localhost:8761/eureka"
    eureka_client_register_with_eureka: bool = True
    eureka_client_fetch_registry: bool = True
    eureka_instance_prefer_ip_address: bool = True
    eureka_instance_instance_id: str = "fraud-service:8085"
    eureka_client_healthcheck_enabled: bool = True

    # Actuator
    management_endpoints_web_exposure_include: str = "health,info,metrics"
    management_endpoint_health_show_details: str = "always"
    management_info_env_enabled: bool = True
    info_app_name: str = "fraud-service"
    info_app_version: str = "1.0.0"
    info_app_description: str = "SafePay - MS5 Fraud Detection Service"

    # Database (PostgreSQL)
    spring_datasource_url: str = "postgresql+psycopg://postgres:admin@localhost:5432/fraud_db"
    spring_datasource_username: str = "postgres"
    spring_datasource_password: str = "admin"
    spring_jpa_hibernate_ddl_auto: str = "update"

    # Swagger / OpenAPI
    springdoc_swagger_ui_path: str = "/swagger-ui.html"
    springdoc_api_docs_path: str = "/v3/api-docs"

    # Regles de detection (rapport 4.9 : montant, frequence, pays)
    safepay_fraud_amount_suspicious: Decimal = Decimal("5000")
    safepay_fraud_amount_rejected: Decimal = Decimal("20000")
    safepay_fraud_amount_suspicious_eur: Decimal = Decimal("5000")
    safepay_fraud_amount_rejected_eur: Decimal = Decimal("20000")
    safepay_fraud_amount_suspicious_usd: Decimal = Decimal("5000")
    safepay_fraud_amount_rejected_usd: Decimal = Decimal("20000")
    safepay_fraud_frequency_max_checks: int = 3
    safepay_fraud_frequency_window_minutes: int = 10
    safepay_fraud_home_country: str = "TN"
    safepay_fraud_score_suspicious: int = 40
    safepay_fraud_score_rejected: int = 80

    # User Service (verification obligatoire d'eligibilite)
    user_service_url: str = "http://localhost:8086"
    user_service_timeout_seconds: float = 2.0
    service_token_url: str = "http://localhost:8099/realms/SafePay/protocol/openid-connect/token"
    service_client_id: str = "fraud-service"
    service_client_secret: str = ""

    # Verification locale des JWT emis par le realm SafePay.
    keycloak_issuer: str = "http://localhost:8099/realms/SafePay"
    keycloak_jwks_url: str = "http://localhost:8099/realms/SafePay/protocol/openid-connect/certs"

    # RabbitMQ (aligne sur Backend/compose.yaml)
    spring_rabbitmq_host: str = "localhost"
    spring_rabbitmq_port: int = 5672
    spring_rabbitmq_username: str = "wallet"
    spring_rabbitmq_password: str = "wallet-dev"
    safepay_events_exchange: str = "safepay.events"
    safepay_fraud_payment_queue: str = "safepay.fraud.payment-events"
    safepay_outbox_poll_seconds: float = 2.0
    rabbitmq_enabled: bool = True

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    @property
    def database_url(self) -> str:
        env_url = os.getenv("DATABASE_URL")
        if env_url:
            if env_url.startswith("jdbc:postgresql://"):
                rest = env_url[len("jdbc:postgresql://"):]
                return f"postgresql+psycopg://{self.spring_datasource_username}:{self.spring_datasource_password}@{rest}"
            return env_url
        url = self.spring_datasource_url
        if url.startswith("jdbc:postgresql://"):
            rest = url[len("jdbc:postgresql://"):]
            return f"postgresql+psycopg://{self.spring_datasource_username}:{self.spring_datasource_password}@{rest}"
        return url


settings = Settings()
