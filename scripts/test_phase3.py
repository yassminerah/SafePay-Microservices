"""Validation destructive pour les seuls comptes fictifs d'une copie safepay-validation-*.

Bibliotheque standard uniquement. Aucun jeton ni mot de passe n'est affiche ou exporte.
"""
import argparse
import base64
import concurrent.futures
import json
import secrets
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from decimal import Decimal
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = "http://localhost:28090"
KC = "http://localhost:28099"
RESULTS = []
HTTP = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def raw(method, url, headers=None, body=None, form=False):
    # Docker publie cette copie sur IPv4 ; evite l'attente IPv6 localhost sous Windows.
    url = url.replace("://localhost:", "://127.0.0.1:")
    headers = dict(headers or {})
    if body is not None:
        data = urllib.parse.urlencode(body).encode() if form else json.dumps(body).encode()
        headers["Content-Type"] = "application/x-www-form-urlencoded" if form else "application/json"
    else:
        data = None
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with HTTP.open(req, timeout=15) as response:
            content = response.read()
            return response.status, json.loads(content) if content else None
    except urllib.error.HTTPError as response:
        content = response.read()
        try:
            result = json.loads(content) if content else None
        except ValueError:
            result = {"message": "Reponse non JSON"}
        return response.code, result


class Actor:
    def __init__(self, username, password, client, realm="SafePay"):
        self.username, self.password, self.client, self.realm = username, password, client, realm
        self.expires = 0
        self.token = None

    def headers(self):
        if time.monotonic() >= self.expires:
            body = {"grant_type": "password", "client_id": self.client["clientId"],
                    "username": self.username, "password": self.password}
            if self.client.get("secret"):
                body["client_secret"] = self.client["secret"]
            status, result = raw("POST", f"{KC}/realms/{self.realm}/protocol/openid-connect/token", body=body, form=True)
            assert status == 200, f"Connexion du compte de validation refusee : {status}"
            self.token = result["access_token"]
            self.expires = time.monotonic() + result["expires_in"] - 20
        return {"Authorization": "Bearer " + self.token}

    def subject(self):
        self.headers()
        part = self.token.split(".")[1]
        return json.loads(base64.urlsafe_b64decode(part + "=" * (-len(part) % 4)))["sub"]


def check(name, method, path, expected, actor=None, body=None, base=BASE):
    status, result = raw(method, base + path, actor.headers() if actor else None, body)
    assert status == expected, f"{name} : HTTP {status}, attendu {expected}, reponse={result}"
    RESULTS.append({"test": name, "http": status})
    print(f"OK {name} ({status})", flush=True)
    return result


def poll(name, read, predicate, timeout=35):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        value = read()
        if predicate(value):
            print(f"OK {name}", flush=True)
            RESULTS.append({"test": name, "result": "OK"})
            return value
        time.sleep(0.4)
    raise AssertionError(name + " : delai depasse")


def docker(*args, input_text=None):
    return subprocess.run(["docker", *args], input=input_text, text=True, check=True, capture_output=True).stdout.strip()


def wait_health(container):
    poll("reprise " + container, lambda: docker("inspect", container, "--format", "{{.State.Health.Status}}"),
         lambda state: state == "healthy", timeout=100)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--project", default="safepay-validation-phase3")
    args = parser.parse_args()
    assert args.project.startswith("safepay-validation-"), "Copie de validation uniquement"
    config = json.loads((ROOT / ".local/validation/compose.json").read_text(encoding="utf-8-sig"))
    assert config["name"] == args.project, "Le projet Compose ne correspond pas"
    assert config["services"]["keycloak"]["container_name"] == args.project + "-keycloak"
    realm = json.loads((ROOT / "Backend/microservices/user-service/keycloak/SafePay-realm.json").read_text(encoding="utf-8-sig"))
    oauth = next(c for c in realm["clients"] if c["clientId"] == "user-service")

    def demo(username):
        user = next(u for u in realm["users"] if u["username"] == username)
        return Actor(username, user["credentials"][0]["value"], oauth)

    admin = demo("admin@safepay.tn")
    analyst = demo("analyste@safepay.tn")
    env = config["services"]["keycloak"]["environment"]
    master = Actor(env["KC_BOOTSTRAP_ADMIN_USERNAME"], env["KC_BOOTSTRAP_ADMIN_PASSWORD"], {"clientId": "admin-cli"}, "master")
    _, clients = raw("GET", KC + "/admin/realms/SafePay/clients?clientId=user-service", master.headers())
    client_id = clients[0]["id"]
    _, role = raw("GET", KC + f"/admin/realms/SafePay/clients/{client_id}/roles/CLIENT", master.headers())

    def account():
        email = "phase3-" + uuid.uuid4().hex + "@example.test"
        password = secrets.token_urlsafe(20)
        code, _ = raw("POST", KC + "/admin/realms/SafePay/users", master.headers(), {
            "username": email, "email": email, "enabled": True, "emailVerified": True,
            "firstName": "Validation", "lastName": "PhaseTrois", "requiredActions": [],
            "credentials": [{"type": "password", "value": password, "temporary": False}],
        })
        assert code == 201, "Creation du compte fictif Keycloak refusee"
        _, users = raw("GET", KC + "/admin/realms/SafePay/users?exact=true&username=" + urllib.parse.quote(email), master.headers())
        uid = users[0]["id"]
        code, _ = raw("POST", KC + f"/admin/realms/SafePay/users/{uid}/role-mappings/clients/{client_id}", master.headers(), [role])
        assert code == 204, "Attribution du role CLIENT refusee"
        actor = Actor(email, password, oauth)
        data = {"firstName": "Validation", "lastName": "PhaseTrois", "email": email,
                "phoneNumber": "+21629001234", "role": "ADMIN", "kycStatus": "VERIFIED"}
        profile = check("creation profil propre, role impose", "POST", "/api/users", 201, actor, data)
        assert profile["role"] == "CLIENT" and profile["kycStatus"] == "PENDING"
        check("doublon profil", "POST", "/api/users", 409, actor, data)
        check("KYC par admin", "PATCH", f"/api/admin/users/{profile['id']}/kyc", 200, admin, {"kycStatus": "VERIFIED"})
        return actor, profile["id"]

    a, aid = account()
    b, bid = account()
    check("lecture profil", "GET", "/api/users/me", 200, a)
    check("modification profil", "PATCH", "/api/users/me", 200, a, {"phoneNumber": "+21629001235", "role": "ADMIN"})
    assert check("role conserve", "GET", "/api/users/me", 200, a)["role"] == "CLIENT"
    check("email distinct de Keycloak refuse", "PATCH", "/api/users/me", 400, a, {"email": "other@example.test"})
    check("admin sans token", "GET", "/api/admin/users", 401)
    check("client ne ferme pas un autre compte", "DELETE", f"/api/admin/users/{bid}", 403, a)

    def wallet(actor, owner, currency):
        return check("creation portefeuille " + currency, "POST", "/api/wallets", 201, actor, {"userId": owner, "currency": currency})["id"]

    source, target = wallet(a, aid, "TND"), wallet(b, bid, "TND")
    empty = wallet(a, aid, "EUR")
    usd_a, usd_b = wallet(a, aid, "USD"), wallet(b, bid, "USD")
    zero_b = wallet(b, bid, "EUR")
    check("doublon portefeuille", "POST", "/api/wallets", 409, a, {"userId": aid, "currency": "TND"})
    check("portefeuille absent", "GET", "/api/wallets/" + str(uuid.uuid4()), 404, a)
    check("portefeuille tiers inaccessible", "GET", f"/api/wallets/{source}", 403, b)
    check("cloture tiers refusee", "DELETE", f"/api/wallets/{source}", 403, b)
    check("libelle invalide", "PATCH", f"/api/wallets/{source}", 400, a, {"label": " "})
    changed = check("modification libelle sans modification solde", "PATCH", f"/api/wallets/{source}", 200, a,
                    {"label": "Epargne test", "balance": 999, "status": "CLOSED"})
    assert changed["label"] == "Epargne test" and Decimal(str(changed["balance"])) == 0 and changed["status"] == "ACTIVE"
    check("cloture portefeuille vide", "DELETE", f"/api/wallets/{empty}", 204, a)
    check("cloture idempotente", "DELETE", f"/api/wallets/{empty}", 204, a)
    assert check("portefeuille cloture conserve", "GET", f"/api/wallets/{empty}", 200, a)["status"] == "CLOSED"
    check("modification apres cloture refusee", "PATCH", f"/api/wallets/{empty}", 409, a, {"label": "Reouverture"})
    check("credit apres cloture refuse", "POST", f"/api/wallets/{empty}/top-up", 409, a, {"operationId": str(uuid.uuid4()), "amount": 1})
    check("alimentation fictive", "POST", f"/api/wallets/{source}/top-up", 200, a, {"operationId": str(uuid.uuid4()), "amount": 100})
    check("cloture solde positif refusee", "DELETE", f"/api/wallets/{source}", 409, a)
    check("blocage client avec solde positif", "PATCH", f"/api/wallets/{source}/block", 200, a, {"reason": "Protection temporaire de validation"})
    check("client ne debloque pas administrativement", "PATCH", f"/api/admin/wallets/{source}/unblock", 403, a, {"reason": "Tentative client"})
    check("cloture portefeuille bloque refusee", "DELETE", f"/api/wallets/{source}", 409, a)
    check("deblocage admin motive", "PATCH", f"/api/admin/wallets/{source}/unblock", 200, admin, {"reason": "Verification terminee"})
    block_history = check("historique blocage", "GET", f"/api/admin/wallets/{source}/status-history", 200, admin)
    assert len(block_history) == 2 and block_history[0]["actor"] == a.subject() and block_history[1]["actor"] == admin.subject()
    check("blocage administratif avec fonds", "PATCH", f"/api/admin/wallets/{source}/block", 200, admin,
          {"reason": "Controle administratif de validation"})
    blocked_wallet = check("fonds conserves pendant blocage", "GET", f"/api/wallets/{source}", 200, a)
    assert Decimal(str(blocked_wallet["balance"])) == Decimal("100") and blocked_wallet["blockSource"] == "ADMIN"
    check("resolution du blocage administratif", "PATCH", f"/api/admin/wallets/{source}/unblock", 200, admin,
          {"reason": "Controle resolu apres verification"})

    def card(actor, owner, wid):
        return check("creation carte", "POST", "/api/cards", 201, actor,
                     {"userId": owner, "walletId": wid, "spendingLimit": 100, "limitPeriod": "MONTHLY"})["id"]

    first_card = card(a, aid, source)
    check("carte tiers inaccessible", "GET", f"/api/cards/{first_card}", 403, b)
    check("plafond invalide", "PUT", f"/api/cards/{first_card}/limit", 400, a, {"spendingLimit": -1, "limitPeriod": "DAILY"})
    check("modification plafond", "PUT", f"/api/cards/{first_card}/limit", 200, a, {"spendingLimit": 200, "limitPeriod": "DAILY"})
    check("resiliation definitive", "DELETE", f"/api/cards/{first_card}", 204, a)
    check("resiliation idempotente", "DELETE", f"/api/cards/{first_card}", 204, a)
    assert check("carte resiliee conservee", "GET", f"/api/cards/{first_card}", 200, a)["status"] == "TERMINATED"
    check("reouverture carte resiliee refusee", "PATCH", f"/api/cards/{first_card}/unblock", 409, a)
    second_card = card(a, aid, source)
    check("admin consulte cartes", "GET", "/api/admin/cards", 200, admin)
    check("client refuse en administration cartes", "GET", "/api/admin/cards", 403, a)

    def request(owner, src, dst, amount, currency="TND", device="phase3-device-known", card_id=None):
        body = {"userId": owner, "sourceWalletId": src, "destinationWalletId": dst,
                "paymentType": "TRANSFER", "amount": amount, "currency": currency,
                "country": "TN", "deviceId": device, "idempotencyKey": str(uuid.uuid4())}
        if card_id:
            body["cardId"] = card_id
        return body

    def payment(pid):
        code, value = raw("GET", BASE + f"/api/payments/{pid}", a.headers())
        assert code == 200
        return value

    normal_body = request(aid, source, target, 1)
    check("paiement depuis portefeuille cloture refuse", "POST", "/api/transfers", 422, a,
          request(aid, empty, target, 1, "EUR"))
    check("paiement carte resiliee refuse", "POST", "/api/transfers", 422, a,
          request(aid, source, target, 1, card_id=first_card))
    normal = check("transfert normal", "POST", "/api/transfers", 201, a, normal_body)
    assert normal["status"] == "COMPLETED"
    replay = check("rejeu idempotent", "POST", "/api/transfers", 201, a, normal_body)
    assert replay["id"] == normal["id"]
    check("recu conserve", "GET", f"/api/payments/{normal['id']}/receipt", 200, a)
    check("annulation paiement execute refusee", "POST", f"/api/payments/{normal['id']}/cancel", 409, a)
    check("PUT paiement generique interdit", "PUT", f"/api/payments/{normal['id']}", 403, a, normal_body)
    check("DELETE paiement generique interdit", "DELETE", f"/api/payments/{normal['id']}", 403, a)
    _, docs = raw("GET", BASE + "/v3/api-docs/services/payment")
    for methods in docs["paths"].values():
        assert "put" not in methods and "delete" not in methods

    review = check("paiement carte en revue", "POST", "/api/transfers", 202, a,
                   request(aid, source, target, 2, device="phase3-device-new", card_id=second_card))
    assert review["status"] == "PENDING_REVIEW"
    check("reservation empeche resiliation", "DELETE", f"/api/cards/{second_card}", 409, a)
    _, alerts = raw("GET", BASE + "/api/fraud/alerts/me", a.headers())
    alert = next(x for x in alerts if x["paymentId"] == review["id"])
    check("client ne decide pas", "PATCH", f"/api/admin/fraud/alerts/{alert['id']}/decision", 403, a, {"decision": "APPROVED"})
    check("approbation manuelle", "PATCH", f"/api/admin/fraud/alerts/{alert['id']}/decision", 200, analyst,
          {"decision": "APPROVED", "reason": "Validation phase 3"})
    poll("paiement approuve recontrole puis execute", lambda: payment(review["id"]), lambda x: x["status"] == "COMPLETED")

    def terminate_after_release():
        return raw("DELETE", BASE + f"/api/cards/{second_card}", a.headers())[0]
    poll("reservation liberee apres evenement Payment", terminate_after_release, lambda x: x == 204)

    forged = request(aid, usd_a, usd_b, 6000, "USD")
    forged["status"] = "COMPLETED"; forged["fraudCheckId"] = str(uuid.uuid4())
    cancelled = check("statut client forge ignore", "POST", "/api/transfers", 202, a, forged)
    assert cancelled["status"] == "PENDING_REVIEW" and cancelled["fraudCheckId"] != forged["fraudCheckId"]
    check("operation en attente empeche cloture a solde nul", "DELETE", f"/api/wallets/{usd_a}", 409, a)
    check("annulation confirmee", "POST", f"/api/payments/{cancelled['id']}/cancel", 200, a)
    assert payment(cancelled["id"])["status"] == "CANCELLED"
    check("annulation repetee", "POST", f"/api/payments/{cancelled['id']}/cancel", 200, a)

    replay_code = f'''import json, pika
from app.config import settings
c=pika.BlockingConnection(pika.ConnectionParameters(host=settings.spring_rabbitmq_host,
    credentials=pika.PlainCredentials(settings.spring_rabbitmq_username,settings.spring_rabbitmq_password)))
c.channel().basic_publish(exchange=settings.safepay_events_exchange,routing_key="fraud.review.completed",
    body=json.dumps({{"paymentId":"{cancelled['id']}","decision":"APPROVED"}}).encode(),
    properties=pika.BasicProperties(content_type="application/json",delivery_mode=2))
c.close()
'''
    docker("exec", "-i", args.project + "-fraud-service", "python", "-", input_text=replay_code)
    check("reprise paiement annule sans debit", "POST", f"/api/payments/{cancelled['id']}/retry", 200, a)
    assert payment(cancelled["id"])["status"] == "CANCELLED"

    fraud_race = check("transaction suspecte pour revue concurrente", "POST", "/api/transfers", 202, a,
                       request(aid, usd_a, usd_b, 6001, "USD"))
    assert fraud_race["status"] == "PENDING_REVIEW"
    _, own_alerts = raw("GET", BASE + "/api/fraud/alerts/me", a.headers())
    _, other_alerts = raw("GET", BASE + "/api/fraud/alerts/me", b.headers())
    assert other_alerts == []
    alert = next(x for x in own_alerts if x["paymentId"] == fraud_race["id"])
    headers = analyst.headers()
    headers["X-User-Id"] = str(uuid.uuid4())
    def decide():
        return raw("PATCH", BASE + f"/api/admin/fraud/alerts/{alert['id']}/decision", headers,
                   {"decision": "REJECTED", "reason": "Revue concurrente de validation"})[0]
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        codes = sorted(pool.map(lambda _: decide(), range(2)))
    assert codes == [200, 409], f"Decisions concurrentes : {codes}"
    audit_code = f'''from uuid import UUID
from sqlalchemy import select
from app.database import SessionLocal
from app.models.entities import FraudDecisionHistory
with SessionLocal() as s:
    rows=s.scalars(select(FraudDecisionHistory).where(FraudDecisionHistory.alert_id==UUID("{alert['id']}"))).all()
    assert len(rows)==1
    assert str(rows[0].reviewed_by)=="{analyst.subject()}"
print("audit unique et identite JWT confirmes")
'''
    print(docker("exec", "-i", args.project + "-fraud-service", "python", "-", input_text=audit_code), flush=True)
    audit_api = check("historique des decisions visible analyste", "GET", f"/api/admin/fraud/alerts/{alert['id']}/history", 200, analyst)
    assert len(audit_api) == 1 and audit_api[0]["reviewedBy"] == analyst.subject()
    RESULTS.append({"test": "decisions concurrentes PostgreSQL et audit JWT", "codes": codes})
    poll("refus analyste transmis a Payment", lambda: payment(fraud_race["id"]), lambda x: x["status"] == "REJECTED")
    check("cloture USD apres resolution", "DELETE", f"/api/wallets/{usd_a}", 204, a)
    check("cloture destinataire USD", "DELETE", f"/api/wallets/{usd_b}", 204, b)

    # Aucune panne ne concerne l'environnement principal.
    docker("stop", args.project + "-fraud-service")
    try:
        outage = check("fraude indisponible aucun contournement", "POST", "/api/transfers", 202, a, request(aid, source, target, 3))
        assert outage["status"] == "PENDING" and outage["fraudCheckId"] is None
    finally:
        docker("start", args.project + "-fraud-service")
    wait_health(args.project + "-fraud-service")
    wait_health(args.project + "-api-gateway")
    poll("reprise apres panne Fraud", lambda: raw("POST", BASE + f"/api/payments/{outage['id']}/retry", a.headers()),
         lambda x: x[0] == 200 and x[1]["status"] == "COMPLETED")
    no_funds = check("solde insuffisant retourne 422", "POST", "/api/transfers", 422, a, request(aid, source, target, 1000))
    assert no_funds["status"] == "FAILED"

    docker("stop", args.project + "-payment-service")
    try:
        check("controle engagements indisponible refuse cloture", "DELETE", f"/api/wallets/{zero_b}", 503, b,
              base="http://localhost:28088")
    finally:
        docker("start", args.project + "-payment-service")
    wait_health(args.project + "-payment-service")
    wait_health(args.project + "-api-gateway")
    assert check("portefeuille reste ouvert apres panne", "GET", f"/api/wallets/{zero_b}", 200, b)["status"] == "ACTIVE"
    check("cloture apres reprise controles", "DELETE", f"/api/wallets/{zero_b}", 204, b)

    _, balance_a = raw("GET", BASE + f"/api/wallets/{source}/balance", a.headers())
    _, balance_b = raw("GET", BASE + f"/api/wallets/{target}/balance", b.headers())
    assert Decimal(str(balance_a["balance"])) == Decimal("94") and Decimal(str(balance_b["balance"])) == Decimal("6")
    returned = check("retour des fonds fictifs", "POST", "/api/transfers", 201, b, request(bid, target, source, 6, device="phase3-receiver-device"))
    assert returned["status"] == "COMPLETED"
    final_card = card(b, bid, target)
    check("fermeture compte actif refusee", "DELETE", f"/api/admin/users/{bid}", 409, admin)
    check("cloture exige resiliation cartes associees", "DELETE", f"/api/wallets/{target}", 409, b)
    check("resiliation carte avant cloture", "DELETE", f"/api/cards/{final_card}", 204, b)
    check("cloture portefeuille vide avant suspension", "DELETE", f"/api/wallets/{target}", 204, b)
    check("suspension avant fermeture", "PATCH", f"/api/admin/users/{bid}/status", 200, admin, {"status": "SUSPENDED"})
    check("fermeture logique compte", "DELETE", f"/api/admin/users/{bid}", 204, admin)
    check("fermeture compte idempotente", "DELETE", f"/api/admin/users/{bid}", 204, admin)
    assert check("profil CLOSED conserve", "GET", f"/api/admin/users/{bid}", 200, admin)["accountStatus"] == "CLOSED"
    check("reactivation compte CLOSED interdite", "PATCH", f"/api/admin/users/{bid}/status", 409, admin, {"status": "ACTIVE"})
    check("creation portefeuille apres fermeture interdite", "POST", "/api/wallets", 409, b, {"userId": bid, "currency": "EUR"})
    check("historique client ferme accessible", "GET", f"/api/payments?userId={bid}", 200, b)
    _, final_balance = raw("GET", BASE + f"/api/wallets/{source}/balance", a.headers())
    assert Decimal(str(final_balance["balance"])) == Decimal("100")
    assert payment(cancelled["id"])["status"] == "CANCELLED"
    output = ROOT / ".local/phase3-results.json"
    output.write_text(json.dumps({"project": args.project, "tests": RESULTS}, indent=2), encoding="utf-8")
    print(f"Validation terminee : {len(RESULTS)} controles enregistres ; aucun fonds reel ni volume principal modifie.", flush=True)


if __name__ == "__main__":
    main()
