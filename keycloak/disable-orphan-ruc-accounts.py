#!/usr/bin/env python3
"""
Keycloak RUC accounts (11-digit usernames) with no municipality or entity left in Mongo can still sign in.
Dry run by default: prints counts only. --disable sets enabled=false on them (reversible from the admin console;
nothing is deleted). Usage (from vg-ms-api-gateway/, Keycloak up):
  python3 keycloak/disable-orphan-ruc-accounts.py [--disable]
"""
import json
import sys
import urllib.parse
import urllib.request

from pymongo import MongoClient

DISABLE = "--disable" in sys.argv
env = dict(l.split("=", 1) for l in open(".env").read().splitlines() if "=" in l and not l.lstrip().startswith("#"))
env = {k.strip(): v.strip() for k, v in env.items()}
REALM = env.get("KEYCLOAK_REALM") or "PRS"
KC = "http://localhost:8090"
form = urllib.parse.urlencode({"grant_type": "password", "client_id": "admin-cli", "username": env["KEYCLOAK_ADMIN_USERNAME"],
                               "password": env["KEYCLOAK_ADMIN_PASSWORD"]}).encode()
tok = json.load(urllib.request.urlopen(f"{KC}/realms/master/protocol/openid-connect/token", form))["access_token"]


def api(p, method="GET", body=None):
    req = urllib.request.Request(f"{KC}/admin/realms/{REALM}{p}", method=method,
                                 data=None if body is None else json.dumps(body).encode(),
                                 headers={"Authorization": "Bearer " + tok, "Content-Type": "application/json"})
    with urllib.request.urlopen(req) as r:
        raw = r.read()
        return json.loads(raw) if raw else None


kc, first = [], 0
while True:
    page = api(f"/users?first={first}&max=200&briefRepresentation=false")
    kc += page; first += 200
    if len(page) < 200: break
ruc_kc = {u["username"]: u for u in kc if u["username"].isdigit() and len(u["username"]) == 11}
munis = {m["ruc"] for m in MongoClient(env["SPRING_MONGODB_URI_MUNICIPALIDADES"]).get_default_database(default="db_municipalities").municipalities.find({}, {"ruc": 1}) if m.get("ruc")}
ents = set()
edb = MongoClient(env["SPRING_MONGODB_URI_ENTIDADES"])["db_entidades"]
for c in edb.list_collection_names():
    ents |= {d["ruc"] for d in edb[c].find({"ruc": {"$exists": True}}, {"ruc": 1}) if d.get("ruc")}
orph = [u for r, u in ruc_kc.items() if r not in munis and r not in ents]
print(f"keycloak RUC users: {len(ruc_kc)}; orphans (no municipality/entity in Mongo): {len(orph)}; enabled orphans: {sum(1 for u in orph if u.get('enabled'))}")

targets = [u for u in orph if u.get("enabled")]
if not DISABLE:
    print("Dry run: nothing changed. Re-run with --disable to disable them.")
    sys.exit(0)
for u in targets:
    api(f"/users/{u['id']}", "PUT", {"enabled": False})
print(f"disabled: {len(targets)}")
