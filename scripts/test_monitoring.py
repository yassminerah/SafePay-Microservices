"""Verification du monitoring reel, sans creer ni modifier d'operation financiere."""
import argparse
import base64
import json
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PRIVATE = ROOT / ".local/monitoring/secrets"
HTTP = urllib.request.build_opener(urllib.request.ProxyHandler({}))
RESULTS = []


def basic(user, filename):
    password = (PRIVATE / filename).read_text().strip()
    return {"Authorization": "Basic " + base64.b64encode((user + ":" + password).encode()).decode()}


PROM = basic("monitor", "prometheus-password")
GRAFANA = basic("admin", "grafana-password")
METRICS = basic("safepay-metrics", "metrics-password")


def request(url, headers=None, body=None):
    req = urllib.request.Request(url, headers=headers or {}, data=json.dumps(body).encode() if body else None)
    if body:
        req.add_header("Content-Type", "application/json")
    try:
        with HTTP.open(req, timeout=20) as response:
            content = response.read().decode()
            try:
                return response.status, json.loads(content)
            except ValueError:
                return response.status, content
    except urllib.error.HTTPError as ex:
        return ex.code, None


def record(name, **values):
    RESULTS.append({"test": name, **values})
    print("OK " + name + (" : " + json.dumps(values, ensure_ascii=False) if values else ""), flush=True)


def query(expr, via_grafana=False):
    path = "/api/v1/query?" + urllib.parse.urlencode({"query": expr})
    if via_grafana:
        url = "http://127.0.0.1:13000/api/datasources/proxy/uid/safepay-prometheus" + path
        auth = GRAFANA
    else:
        url = "http://127.0.0.1:19090" + path
        auth = PROM
    code, result = request(url, auth)
    assert code == 200 and result["status"] == "success", "Requete metriques refusee"
    return result["data"]["result"]


def wait(name, predicate, timeout=150):
    until = time.monotonic() + timeout
    while time.monotonic() < until:
        try:
            if predicate():
                record(name)
                return
        except (OSError, AssertionError, KeyError, TypeError):
            pass
        time.sleep(3)
    raise AssertionError(name + " : delai depasse")


def targets_ready():
    code, result = request("http://127.0.0.1:19090/api/v1/targets", PROM)
    return code == 200 and len(result["data"]["activeTargets"]) == 11 and all(
        target["health"] == "up" for target in result["data"]["activeTargets"])


def business_rows(metric, label):
    return {row["metric"][label]: int(float(row["value"][1])) for row in query(metric)}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--test-outage", action="store_true", help="Arrete temporairement Config Server, puis le redemarre")
    args = parser.parse_args()
    assert request("http://127.0.0.1:19090/api/v1/targets")[0] == 401
    record("Prometheus refuse un acces sans identifiants")
    assert request("http://127.0.0.1:13000/api/dashboards/uid/safepay-overview")[0] == 401
    record("Grafana refuse un dashboard sans connexion")
    wait("11 cibles Prometheus actives", targets_ready)
    ports = [18086, 18088, 18084, 18087, 18090, 18761, 8888, 8085]
    for port in ports:
        url = f"http://127.0.0.1:{port}/actuator/prometheus"
        assert request(url)[0] == 401, f"Metriques non protegees : {port}"
        assert request(url, METRICS)[0] == 200, f"Collecte metriques refusee : {port}"
    record("8 endpoints de metriques proteges et collectables")

    # Generer uniquement du trafic de consultation reel avec les comptes de demonstration.
    sys.path.insert(0, str(ROOT / "scripts"))
    import test_phase3 as helpers
    realm = json.loads((ROOT / "Backend/microservices/user-service/keycloak/SafePay-realm.json").read_text(encoding="utf-8-sig"))
    oauth = next(c for c in realm["clients"] if c["clientId"] == "user-service")
    def actor(name):
        u = next(u for u in realm["users"] if u["username"] == name)
        session = helpers.Actor(name, u["credentials"][0]["value"], oauth)
        session.realm = "SafePay"
        return session
    helpers.KC = "http://127.0.0.1:8099"
    admin = actor("admin@safepay.tn")
    analyst = actor("analyste@safepay.tn")
    _, profiles = request("http://127.0.0.1:18090/api/admin/users", admin.headers())
    wallets, cards, payments = [], [], []
    for name in ["client@safepay.tn", "receiver@safepay.tn"]:
        user = actor(name)
        code, profile = request("http://127.0.0.1:4200/api/users/me", user.headers())
        assert code == 200
        for collection, path in [(wallets, "wallets/me"), (payments, "payments"), (cards, "cards")]:
            code, rows = request(f"http://127.0.0.1:18090/api/{path}?userId={profile['id']}", user.headers())
            assert code == 200
            collection.extend(rows)
    code, alerts = request("http://127.0.0.1:18090/api/admin/fraud/alerts", analyst.headers())
    assert code == 200
    expected = [("safepay_users", "status", Counter(u["accountStatus"] for u in profiles)),
                ("safepay_wallets", "status", Counter(w["status"] for w in wallets)),
                ("safepay_cards", "status", Counter(c["status"] for c in cards)),
                ("safepay_payments", "status", Counter(p["status"] for p in payments)),
                ("safepay_fraud_alerts", "status", Counter(a["status"] for a in alerts))]
    def values_match():
        return all(all(actual.get(status, 0) == wanted[status] for status in set(actual) | set(wanted))
                   for metric, label, wanted in expected for actual in [business_rows(metric, label)])
    wait("metriques metier identiques aux API reelles", values_match, timeout=90)
    for metric, label, wanted in expected:
        record(metric + " confirme", total=sum(wanted.values()), statuts=dict(wanted))

    code, health = request("http://127.0.0.1:13000/api/datasources/uid/safepay-prometheus/health", GRAFANA)
    assert code == 200 and health["status"] == "OK", "Datasource Grafana non connectee"
    record("datasource Grafana connectee a Prometheus")
    code, data = request("http://127.0.0.1:13000/api/dashboards/uid/safepay-overview", GRAFANA)
    assert code == 200 and len(data["dashboard"]["panels"]) >= 16
    record("dashboard Grafana provisionne", panneaux=len(data["dashboard"]["panels"]))
    wait("echantillons de latence disponibles", lambda: bool(query("rate(http_server_requests_seconds_count[5m])")), timeout=90)
    for panel in data["dashboard"]["panels"]:
        found = []
        for target in panel["targets"]:
            found.extend(query(target["expr"], via_grafana=True))
        if not found and panel["title"] not in {"Alertes de disponibilite", "Taux HTTP 5xx"}:
            raise AssertionError("Graphique sans donnees reelles : " + panel["title"])
        record("graphique Grafana " + panel["title"], series=len(found))
    # Verifier les labels a partir des series collectees, sans exporter les reponses sensibles.
    labels = query('{job=~"safepay-java|safepay-fraud"}')
    forbidden = {"userId", "user_id", "email", "cardId", "card_id", "paymentId", "payment_id", "deviceId", "device_id"}
    assert all(not forbidden.intersection(row["metric"]) for row in labels)
    personal_values = [str(u[key]) for u in profiles for key in ("id", "email")]
    assert all(not any(value in str(label_value) for value in personal_values)
               for row in labels for label_value in row["metric"].values())
    record("aucun label d'identite client dans les metriques collectees")
    if args.test_outage:
        subprocess.run(["docker", "stop", "safepay-config-server"], check=True, capture_output=True)
        try:
            wait("panne Config Server visible dans Prometheus",
                 lambda: any(float(r["value"][1]) == 0 for r in query('up{service="config-server"}')), timeout=60)
            wait("alerte de disponibilite declenchee",
                 lambda: bool(query('ALERTS{alertname="SafePayServiceUnavailable",service="config-server",alertstate="firing"}')), timeout=75)
        finally:
            subprocess.run(["docker", "start", "safepay-config-server"], check=True, capture_output=True)
        wait("reprise Config Server collectee", lambda: bool(query('up{service="config-server"} == 1')),
             timeout=120)
    (ROOT / ".local/monitoring-results.json").write_text(json.dumps(RESULTS, indent=2, ensure_ascii=False), encoding="utf-8")
    print("Monitoring valide sur les donnees reelles de l'application.", flush=True)


if __name__ == "__main__":
    main()
