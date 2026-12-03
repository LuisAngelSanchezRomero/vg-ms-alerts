#!/usr/bin/env bash
# Service-to-service credentials (SEC-011): applies the SVC_* realm roles and the svc-* confidential clients from
# PRS-realm.json to an already-imported realm. Idempotent. Each svc-* service account ends with exactly the SVC_* roles
# the realm file gives it (least privilege per operation). Secrets come from .env (SVC_<MICRO>_CLIENT_SECRET).
# Usage (from vg-ms-api-gateway/, Keycloak up): ./keycloak/apply-service-clients.sh [server-url]
set -euo pipefail
cd "$(dirname "$0")/.."

# A missing variable yields "" instead of aborting silently under pipefail.
# No .env (keycloak-init container): falls back to the environment variable of the same name.
env_value() { local v; v=$(grep -E "^$1=" .env 2>/dev/null | tail -1 | cut -d= -f2-) || true; printf %s "${v:-${!1:-}}"; }
SERVER=${1:-http://localhost:8090}
REALM=$(env_value KEYCLOAK_REALM || true); REALM=${REALM:-PRS}
REALM_FILE=keycloak/realm/PRS-realm.json

uri() { printf %s "$(env_value "$1")" | jq -sRr '@uri'; }
refresh_token() {
  TOKEN=$(printf 'grant_type=password&client_id=admin-cli&username=%s&password=%s' \
            "$(uri KEYCLOAK_ADMIN_USERNAME)" "$(uri KEYCLOAK_ADMIN_PASSWORD)" \
          | curl -sS -f "$SERVER/realms/master/protocol/openid-connect/token" -d @- | jq -r .access_token)
}
refresh_token
api() { curl -sS -f -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$@"; }
api_quiet() { curl -sf -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$@"; }
ADMIN="$SERVER/admin/realms/$REALM"

# 0. Client scopes and their mappers (the token claims). A realm imported from an older file keeps its old scopes, so claims
#    the services rely on (sub from "basic", realm_access.roles from "roles", uid/mid from "prs-claims") can be missing.
#    Adds every scope and mapper of the realm file that is missing (by name); never edits or deletes existing ones.
SCOPES_JSON=$(api "$ADMIN/client-scopes")
scope_id() { printf %s "$SCOPES_JSON" | jq -r --arg n "$1" '.[] | select(.name == $n) | .id'; }
while read -r SC; do
  NAME=$(echo "$SC" | jq -r .name)
  SID=$(scope_id "$NAME")
  if [ -z "$SID" ]; then
    echo "$SC" | api -X POST "$ADMIN/client-scopes" -d @- >/dev/null
    SCOPES_JSON=$(api "$ADMIN/client-scopes")
    echo "client scope $NAME created"
    continue
  fi
  HAVE=$(api "$ADMIN/client-scopes/$SID/protocol-mappers/models" | jq -c '[.[].name]')
  echo "$SC" | jq -c --argjson h "$HAVE" '.protocolMappers[] | select(.name as $n | $h | index($n) | not)' | while read -r M; do
    echo "$M" | api -X POST "$ADMIN/client-scopes/$SID/protocol-mappers/models" -d @- >/dev/null
    echo "client scope $NAME: mapper $(echo "$M" | jq -r .name) added"
  done
done < <(jq -c '.clientScopes[] | del(.id) | .protocolMappers |= ((. // []) | map(del(.id)))' "$REALM_FILE")
# "basic" carries sub (Keycloak 25+): default on the realm and on every client, or calls made on behalf of a user fail.
BASIC_ID=$(scope_id basic)
CLIENTS_JSON=$(api "$ADMIN/clients?max=1000")
# 409 = already a default scope (Keycloak refuses the repeat): nothing to do.
api_quiet -X PUT "$ADMIN/default-default-client-scopes/$BASIC_ID" >/dev/null || true
for CID in $(printf %s "$CLIENTS_JSON" | jq -r '.[] | select(.protocol != "saml") | .id'); do
  api_quiet -X PUT "$ADMIN/clients/$CID/default-client-scopes/$BASIC_ID" >/dev/null || true
done
echo "client scope basic: default on every client"
# Default scopes as the realm file declares them (a client without its own list gets the realm defaults), so a scope
# created above reaches the tokens. Adds only; 409 = already assigned.
DEFAULTS=$(jq -c '.defaultDefaultClientScopes // []' "$REALM_FILE")
for NAME in $(echo "$DEFAULTS" | jq -r '.[]'); do
  SID=$(scope_id "$NAME"); [ -z "$SID" ] || api_quiet -X PUT "$ADMIN/default-default-client-scopes/$SID" >/dev/null || true
done
jq -c --argjson d "$DEFAULTS" '.clients[] | {clientId, scopes: (.defaultClientScopes // $d)}' "$REALM_FILE" | while read -r C; do
  CID=$(printf %s "$CLIENTS_JSON" | jq -r --arg cid "$(echo "$C" | jq -r .clientId)" '.[] | select(.clientId == $cid) | .id' | head -n1)
  [ -n "$CID" ] || continue
  for NAME in $(echo "$C" | jq -r '.scopes[]'); do
    SID=$(scope_id "$NAME"); [ -z "$SID" ] || api_quiet -X PUT "$ADMIN/clients/$CID/default-client-scopes/$SID" >/dev/null || true
  done
done
echo "default client scopes: as in the realm file"

# 1. SVC_* realm roles
jq -c '.roles.realm[] | select(.name | startswith("SVC_"))' "$REALM_FILE" | while read -r ROLE; do
  NAME=$(echo "$ROLE" | jq -r .name)
  if ! api_quiet "$ADMIN/roles/$NAME" >/dev/null 2>&1; then
    echo "$ROLE" | api -X POST "$ADMIN/roles" -d @- >/dev/null
    echo "role $NAME created"
  fi
done

# Creates or updates CLIENT from the realm file with SECRET; leaves its id in ID.
upsert_client() {
  local BODY
  BODY=$(jq -c --arg c "$1" --arg s "$2" '.clients[] | select(.clientId == $c) | .secret = $s' "$REALM_FILE")
  ID=$(api "$ADMIN/clients?clientId=$1" | jq -r '.[0].id // empty')
  if [ -z "$ID" ]; then
    echo "$BODY" | api -X POST "$ADMIN/clients" -d @- >/dev/null
    ID=$(api "$ADMIN/clients?clientId=$1" | jq -r '.[0].id')
    echo "client $1 created"
  else
    api "$ADMIN/clients/$ID" | jq -c --argjson b "$BODY" '. * $b' | api -X PUT "$ADMIN/clients/$ID" -d @- >/dev/null
    echo "client $1 updated"
  fi
}

# 2. svc-* clients, secret from .env, service account roles = exactly the realm file's
refresh_token
SKIPPED=""
for CLIENT in $(jq -r '.clients[].clientId | select(startswith("svc-"))' "$REALM_FILE"); do
  VAR="SVC_$(echo "${CLIENT#svc-}" | tr '[:lower:]' '[:upper:]')_CLIENT_SECRET"
  SECRET=$(env_value "$VAR")
  [ -n "$SECRET" ] || { echo "client $CLIENT SKIPPED: $VAR is missing or empty in .env" >&2; SKIPPED="$SKIPPED $CLIENT"; continue; }
  upsert_client "$CLIENT" "$SECRET"
  SA=$(api "$ADMIN/clients/$ID/service-account-user" | jq -r .id)
  WANTED=$(jq -c --arg u "service-account-$CLIENT" '[.users[] | select(.username == $u) | .realmRoles[]]' "$REALM_FILE")
  CURRENT=$(api "$ADMIN/users/$SA/role-mappings/realm")
  ADD=$(api "$ADMIN/users/$SA/role-mappings/realm/available" | jq -c --argjson w "$WANTED" '[.[] | select(.name as $n | $w | index($n))]')
  REMOVE=$(echo "$CURRENT" | jq -c --argjson w "$WANTED" '[.[] | select((.name | startswith("SVC_")) and (.name as $n | $w | index($n) | not))]')
  [ "$ADD" = "[]" ] || echo "$ADD" | api -X POST "$ADMIN/users/$SA/role-mappings/realm" -d @- >/dev/null
  [ "$REMOVE" = "[]" ] || echo "$REMOVE" | api -X DELETE "$ADMIN/users/$SA/role-mappings/realm" -d @- >/dev/null
  echo "  $CLIENT roles: $(echo "$WANTED" | jq -r 'join(",")')"
  # SEC-003: a client with fullScopeAllowed=false and a scopeMappings entry gets exactly those realm roles in its token.
  if jq -e --arg c "$CLIENT" 'any(.scopeMappings[]?; .client == $c)' "$REALM_FILE" >/dev/null; then
    SCOPE=$(jq -c --arg c "$CLIENT" '[.scopeMappings[] | select(.client == $c) | .roles[]]' "$REALM_FILE")
    SADD=$(api "$ADMIN/clients/$ID/scope-mappings/realm/available" | jq -c --argjson w "$SCOPE" '[.[] | select(.name as $n | $w | index($n))]')
    SREMOVE=$(api "$ADMIN/clients/$ID/scope-mappings/realm" | jq -c --argjson w "$SCOPE" '[.[]? | select(.name as $n | $w | index($n) | not)]')
    [ "$SADD" = "[]" ] || echo "$SADD" | api -X POST "$ADMIN/clients/$ID/scope-mappings/realm" -d @- >/dev/null
    [ "$SREMOVE" = "[]" ] || echo "$SREMOVE" | api -X DELETE "$ADMIN/clients/$ID/scope-mappings/realm" -d @- >/dev/null
    echo "  $CLIENT token scope: $(echo "$SCOPE" | jq -r 'join(",")')"
  fi
done
# 3. vg-ms-users-admin: vg-ms-users writes identities through the admin API with it. Secret from
#    USERS_KEYCLOAK_ADMIN_CLIENT_SECRET; its service account gets the realm file's realm-management roles (manage-users).
refresh_token
UA=vg-ms-users-admin
SECRET=$(env_value USERS_KEYCLOAK_ADMIN_CLIENT_SECRET)
if [ -z "$SECRET" ]; then
  echo "client $UA SKIPPED: USERS_KEYCLOAK_ADMIN_CLIENT_SECRET is missing or empty" >&2; SKIPPED="$SKIPPED $UA"
else
  upsert_client "$UA" "$SECRET"
  SA=$(api "$ADMIN/clients/$ID/service-account-user" | jq -r .id)
  RM=$(api "$ADMIN/clients?clientId=realm-management" | jq -r '.[0].id')
  WANTED=$(jq -c --arg u "service-account-$UA" '[.users[] | select(.username == $u) | .clientRoles["realm-management"][]?]' "$REALM_FILE")
  ADD=$(api "$ADMIN/users/$SA/role-mappings/clients/$RM/available" | jq -c --argjson w "$WANTED" '[.[] | select(.name as $n | $w | index($n))]')
  [ "$ADD" = "[]" ] || echo "$ADD" | api -X POST "$ADMIN/users/$SA/role-mappings/clients/$RM" -d @- >/dev/null
  # fullScopeAllowed=false: the token only carries the roles also in its scope mapping (realm file clientScopeMappings).
  SADD=$(api "$ADMIN/clients/$ID/scope-mappings/clients/$RM/available" | jq -c --argjson w "$WANTED" '[.[] | select(.name as $n | $w | index($n))]')
  [ "$SADD" = "[]" ] || echo "$SADD" | api -X POST "$ADMIN/clients/$ID/scope-mappings/clients/$RM" -d @- >/dev/null
  echo "  $UA realm-management roles (and token scope): $(echo "$WANTED" | jq -r 'join(",")')"
fi
[ -z "$SKIPPED" ] || { echo "Not applied (missing secret):$SKIPPED" >&2; exit 1; }
