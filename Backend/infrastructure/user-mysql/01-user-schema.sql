-- Les UUID restent des references stables de 16 octets avec Hibernate 6.
CREATE TABLE users (
  id BINARY(16) NOT NULL PRIMARY KEY,
  keycloak_id VARCHAR(255) UNIQUE,
  first_name VARCHAR(255) NOT NULL,
  last_name VARCHAR(255) NOT NULL,
  email VARCHAR(255) NOT NULL UNIQUE,
  phone_number VARCHAR(255),
  role ENUM('ADMIN','CLIENT','FRAUD_ANALYST') NOT NULL,
  kyc_status ENUM('PENDING','REJECTED','VERIFIED') NOT NULL,
  account_status ENUM('ACTIVE','CLOSED','SUSPENDED') NOT NULL,
  created_at DATETIME(6) NOT NULL
);
CREATE TABLE user_outbox (
  event_id BINARY(16) NOT NULL PRIMARY KEY,
  routing_key VARCHAR(255) NOT NULL,
  payload VARCHAR(2000) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  sent_at DATETIME(6)
);
