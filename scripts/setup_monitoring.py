"""Cree les acces de monitoring locaux sans les afficher ni les suivre dans Git."""
import json
import secrets
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / ".local/monitoring-python"))
try:
    import bcrypt
except ImportError:
    raise SystemExit("Installer bcrypt : python -m pip install --target .local/monitoring-python bcrypt")

folder = root / ".local/monitoring"
secret_folder = folder / "secrets"
secret_folder.mkdir(parents=True, exist_ok=True)

def credential(name):
    path = secret_folder / name
    if not path.exists():
        path.write_text(secrets.token_urlsafe(32), encoding="utf-8")
    return path.read_text(encoding="utf-8").strip()

metrics = credential("metrics-password")
prometheus = credential("prometheus-password")
grafana = credential("grafana-password")
web_file = folder / "web.yml"
if not web_file.exists():
    web_file.write_text("basic_auth_users:\n  monitor: " + json.dumps(bcrypt.hashpw(prometheus.encode(), bcrypt.gensalt()).decode()) + "\n", encoding="utf-8")
env = root / ".env"
lines = env.read_text(encoding="utf-8-sig").splitlines() if env.exists() else []
lines = [line for line in lines if not line.startswith(("SAFEPAY_METRICS_PASSWORD=", "SAFEPAY_PROMETHEUS_PASSWORD=", "COMPOSE_FILE="))]
lines.extend(["SAFEPAY_METRICS_PASSWORD=" + metrics,
              "SAFEPAY_PROMETHEUS_PASSWORD=" + prometheus,
              "COMPOSE_FILE=docker-compose.yml;docker-compose.local-test.yml;docker-compose.monitoring.yml"])
env.write_text("\n".join(lines) + "\n", encoding="utf-8")
(folder / "access.txt").write_text(
    "Grafana : http://localhost:13000\nUtilisateur : admin\nMot de passe : " + grafana +
    "\n\nPrometheus : http://localhost:19090\nUtilisateur : monitor\nMot de passe : " + prometheus +
    "\n\nAcces locaux prives. Ne pas publier ce fichier.\n", encoding="utf-8")
print("Acces generes ou conserves dans .local/monitoring/access.txt ; aucun mot de passe affiche.")
