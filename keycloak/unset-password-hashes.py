#!/usr/bin/env python3
"""
SEC-002, irreversible step (plan Task 9): removes password_hash from Mongo. Passwords already live only in Keycloak
(migrate-bcrypt-hashes.py moved the hashes; vg-ms-municipalidades and vg-ms-usuarios no longer write them).
Targets: municipalities (owner accounts, username = RUC) and users (username = DNI).

- Dry run by default: prints counts only (never hashes or RUCs) and changes nothing.
- Refuses to run if any active account with a hash has no Keycloak user with a password credential (it would lose
  access). Fix those first (migrate-bcrypt-hashes.py) and run again. INACTIVO users (deleted accounts) do not count.
- --apply runs the $unset. Take an Atlas backup (snapshot) BEFORE: there is no way back.

Usage (from vg-ms-api-gateway/, Keycloak up):
  python3 keycloak/unset-password-hashes.py municipalities|users [--apply]
"""
import json
import sys
import urllib.parse
import urllib.request

from pymongo import MongoClient

APPLY = "--apply" in sys.argv
TARGET = next((a for a in sys.argv[1:] if a in ("municipalities", "users")), None)
if TARGET is None:
    sys.exit("Target required: municipalities | users")
KC = "http://localhost:8090"

env = {}
for line in open(".env", encoding="utf-8").read().splitlines():
    if "=" in line and not line.lstrip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip()
REALM = env.get("KEYCLOAK_REALM") or "PRS"

form = urllib.parse.urlencode({"grant_type": "password", "client_id": "admin-cli",
                               "username": env["KEYCLOAK_ADMIN_USERNAME"],
                               "password": env["KEYCLOAK_ADMIN_PASSWORD"]}).encode()
TOKEN = json.load(urllib.request.urlopen(f"{KC}/realms/master/protocol/openid-connect/token", form))["access_token"]


def api(path):
    req = urllib.request.Request(f"{KC}/admin/realms/{REALM}{path}", headers={"Authorization": "Bearer " + TOKEN})
    with urllib.request.urlopen(req) as r:
        return json.loads(r.read() or b"null")


def has_keycloak_password(ruc):
    found = api("/users?" + urllib.parse.urlencode({"username": ruc, "exact": "true"}))
    return bool(found) and any(c.get("type") == "password" for c in api(f"/users/{found[0]['id']}/credentials"))


if TARGET == "municipalities":
    coll = MongoClient(env["SPRING_MONGODB_URI_MUNICIPALIDADES"]).get_default_database(
        default="db_municipalities").municipalities
    login, active = "ruc", lambda d: True
else:
    coll = MongoClient(env["SPRING_MONGODB_URI_USUARIOS"])[env.get("MONGO_USERS_DATABASE") or "db_users"].users
    login, active = "dni", lambda d: d.get("status") != "INACTIVO"
query = {"password_hash": {"$exists": True}}
with_hash = list(coll.find(query, {login: 1, "status": 1}))
missing = sum(1 for d in with_hash if active(d) and (not d.get(login) or not has_keycloak_password(d[login])))
print(f"{TARGET} with password_hash: {len(with_hash)}; active without a Keycloak password: {missing}")
if missing:
    sys.exit("Aborted: those owners would lose access. Run migrate-bcrypt-hashes.py first.")
if not APPLY:
    print("Dry run: nothing changed. Re-run with --apply after the Atlas backup.")
    sys.exit(0)
result = coll.update_many(query, {"$unset": {"password_hash": ""}})
print(f"unset in {result.modified_count} documents; left with password_hash: {coll.count_documents(query)}")
