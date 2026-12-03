#!/usr/bin/env python3
"""
One-off: moves the BCrypt hashes kept in Mongo (users, entidades, municipalities) into Keycloak, so every account
keeps its password after login moves to Keycloak's page. Needs the keycloak-bcrypt provider in the image (it
verifies the imported hash; Keycloak re-hashes to argon2 on the first login).

- Prints counts only: never hashes, DNIs or RUCs.
- Idempotent: an account whose Keycloak user already has a password credential is left alone.
- RUC accounts without a Keycloak user are created first through vg-ms-auth's internal endpoint (same attributes
  as the RUC login), from a throwaway curl container on the Docker network.

Usage (from vg-ms-api-gateway/, stack up):  python3 keycloak/migrate-bcrypt-hashes.py [--dry-run]
"""
import json
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter

from pymongo import MongoClient

DRY_RUN = "--dry-run" in sys.argv
KC = "http://localhost:8090"
AUTH_INTERNAL = "http://vg-ms-auth:9001/internal/identity/institutional-accounts"

env = {}
for line in open(".env", encoding="utf-8").read().splitlines():
    if "=" in line and not line.lstrip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip()
REALM = env.get("KEYCLOAK_REALM") or "PRS"


def admin_token():
    form = urllib.parse.urlencode({"grant_type": "password", "client_id": "admin-cli",
                                   "username": env["KEYCLOAK_ADMIN_USERNAME"],
                                   "password": env["KEYCLOAK_ADMIN_PASSWORD"]}).encode()
    return json.load(urllib.request.urlopen(f"{KC}/realms/master/protocol/openid-connect/token", form))["access_token"]


TOKEN = admin_token()


def svc_token():
    """vg-ms-auth's internal endpoint needs a service token with SVC_IDENTITY_WRITE (SEC-011): svc-entidades has it."""
    form = urllib.parse.urlencode({"grant_type": "client_credentials", "client_id": "svc-entidades",
                                   "client_secret": env["SVC_ENTIDADES_CLIENT_SECRET"]}).encode()
    return json.load(urllib.request.urlopen(f"{KC}/realms/{REALM}/protocol/openid-connect/token", form))["access_token"]


def api(method, path, body=None):
    req = urllib.request.Request(f"{KC}/admin/realms/{REALM}{path}", method=method,
                                 data=None if body is None else json.dumps(body).encode(),
                                 headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json"})
    with urllib.request.urlopen(req) as r:
        raw = r.read()
        return json.loads(raw) if raw else None


def kc_user(username):
    found = api("GET", "/users?" + urllib.parse.urlencode({"username": username, "exact": "true"}))
    return found[0] if found else None


def has_password(user_id):
    return any(c.get("type") == "password" for c in api("GET", f"/users/{user_id}/credentials"))


def import_hash(user_id, bcrypt_hash):
    # Spring writes $2a$; $2b$/$2y$ are the same algorithm, the provider expects the $2a$ prefix.
    value = "$2a$" + bcrypt_hash[4:] if bcrypt_hash[:4] in ("$2b$", "$2y$") else bcrypt_hash
    rep = api("GET", f"/users/{user_id}")
    rep["credentials"] = [{
        "type": "password",
        "credentialData": json.dumps({"hashIterations": int(value.split("$")[2]), "algorithm": "bcrypt",
                                      "additionalParameters": {}}),
        "secretData": json.dumps({"value": value, "salt": "", "additionalParameters": {}}),
    }]
    api("PUT", f"/users/{user_id}", rep)


def ensure_institutional(body):
    """Creates the RUC account in Keycloak through vg-ms-auth (no password: the hash is imported right after)."""
    out = subprocess.run(["docker", "run", "--rm", "--network", "vg-network", "curlimages/curl", "-s", "-o",
                          "/dev/null", "-w", "%{http_code}", "-X", "POST", "-H", "Content-Type: application/json",
                          "-H", "Authorization: Bearer " + svc_token(), "-d", json.dumps(body),
                          AUTH_INTERNAL], capture_output=True, text=True)
    return out.stdout.strip() == "204"


def accounts():
    users_db = MongoClient(env["SPRING_MONGODB_URI_USUARIOS"])[env.get("MONGO_USERS_DATABASE") or "db_users"]
    for u in users_db.users.find({"password_hash": {"$exists": True, "$ne": None}, "status": {"$ne": "INACTIVO"}},
                                 {"dni": 1, "password_hash": 1}):
        yield "users", u.get("dni"), u["password_hash"], None
    ent_db = MongoClient(env["SPRING_MONGODB_URI_ENTIDADES"])["db_entidades"]
    for e in ent_db.entidades.find({"password_hash": {"$exists": True, "$ne": None}}):
        yield "entidades", e.get("ruc"), e["password_hash"], {
            "ruc": e.get("ruc"), "password": None, "businessName": e.get("razon_social"),
            "institutionType": e.get("tipo_entidad"), "institutionId": str(e["_id"]),
            "municipalityId": str(e["municipalidad_id"]) if e.get("municipalidad_id") else None,
            "municipality": False, "active": e.get("estado") == "ACTIVO"}
    mun_client = MongoClient(env["SPRING_MONGODB_URI_MUNICIPALIDADES"])
    mun_db = mun_client.get_default_database(default="db_municipalities")
    for m in mun_db.municipalities.find({"password_hash": {"$exists": True, "$ne": None}}):
        yield "municipalities", m.get("ruc"), m["password_hash"], {
            "ruc": m.get("ruc"), "password": None, "businessName": m.get("business_name"),
            "institutionType": "MUNICIPALIDAD", "institutionId": str(m["_id"]), "municipalityId": str(m["_id"]),
            "municipality": True, "active": m.get("status") == "ACTIVA"}


stats = Counter()
for source, username, bcrypt_hash, institutional in accounts():
    stats[(source, "total")] += 1
    if not username or not bcrypt_hash.startswith("$2"):
        stats[(source, "omitidas_sin_username_o_hash_no_bcrypt")] += 1
        continue
    user = kc_user(username)
    if user is None:
        stats[(source, "sin_usuario_keycloak")] += 1
        if DRY_RUN:
            continue
        if institutional is None or not ensure_institutional(institutional):
            stats[(source, "fallo_crear_usuario")] += 1
            continue
        user = kc_user(username)
        if user is None:
            stats[(source, "fallo_crear_usuario")] += 1
            continue
    if has_password(user["id"]):
        stats[(source, "ya_con_credencial")] += 1
        continue
    if DRY_RUN:
        stats[(source, "a_migrar")] += 1
        continue
    try:
        import_hash(user["id"], bcrypt_hash)
        stats[(source, "migrados")] += 1
    except urllib.error.HTTPError as e:
        stats[(source, f"error_http_{e.code}")] += 1

print("modo:", "dry-run" if DRY_RUN else "real")
for (source, key), n in sorted(stats.items()):
    print(f"  {source:15} {key:40} {n}")
