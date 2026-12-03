#!/usr/bin/env bash
# Applies the public OIDC clients (prs-web, prs-mobile) and the realm login theme from PRS-realm.json to an
# already-imported PRS realm (--import-realm skips existing realms). Idempotent: creates or updates.
# Usage (from vg-ms-api-gateway/, with Keycloak up): ./keycloak/apply-oidc-clients.sh [server-url]
set -euo pipefail
cd "$(dirname "$0")/.."

env_value() { grep -E "^$1=" .env | tail -1 | cut -d= -f2-; }
SERVER=${1:-http://localhost:8090}
REALM=$(env_value KEYCLOAK_REALM || true); REALM=${REALM:-PRS}
REALM_FILE=keycloak/realm/PRS-realm.json

uri() { printf %s "$(env_value "$1")" | jq -sRr '@uri'; }
TOKEN=$(printf 'grant_type=password&client_id=admin-cli&username=%s&password=%s' \
          "$(uri KEYCLOAK_ADMIN_USERNAME)" "$(uri KEYCLOAK_ADMIN_PASSWORD)" \
        | curl -sf "$SERVER/realms/master/protocol/openid-connect/token" -d @- | jq -r .access_token)
api() { curl -sf -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$@"; }
ADMIN="$SERVER/admin/realms/$REALM"

for CLIENT in prs-web prs-mobile; do
  BODY=$(jq -c --arg c "$CLIENT" '.clients[] | select(.clientId == $c)' "$REALM_FILE")
  ID=$(api "$ADMIN/clients?clientId=$CLIENT" | jq -r '.[0].id // empty')
  if [ -z "$ID" ]; then
    echo "$BODY" | api -X POST "$ADMIN/clients" -d @- >/dev/null
    echo "client $CLIENT created"
  else
    # Merge over the current representation so server-side fields (id, protocol mappers) are kept.
    api "$ADMIN/clients/$ID" | jq -c --argjson b "$BODY" '. * $b' | api -X PUT "$ADMIN/clients/$ID" -d @- >/dev/null
    echo "client $CLIENT updated"
  fi
done

THEME=$(jq -r '.loginTheme // empty' "$REALM_FILE")
if [ -n "$THEME" ]; then
  api "$ADMIN" | jq -c --arg t "$THEME" '.loginTheme = $t' | api -X PUT "$ADMIN" -d @- >/dev/null
  echo "realm loginTheme = $THEME"
fi

# Spanish texts of Keycloak's own messages (wrong credentials, disabled account...), server side so every theme uses them.
for LOCALE in $(jq -r '.localizationTexts // {} | keys[]' "$REALM_FILE"); do
  jq -c --arg l "$LOCALE" '.localizationTexts[$l]' "$REALM_FILE" | api -X POST "$ADMIN/localization/$LOCALE" -d @- >/dev/null
  echo "localization $LOCALE applied"
done
