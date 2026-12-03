#!/bin/sh
# Two OWASP ZAP security tests of this service. Runs inside the ZAP image, both locally (scripts/zap-local.sh) and in GitLab.
#   1. anonymous: passive scan without a token. Every protected route must answer 401 (OWASP API2 and API5).
#   2. token:     active scan (injection, XSS, path traversal...) with a SUPER_ADMIN token (OWASP A03).
# The service uses an empty database and a token issuer created here: no real data, users or secrets are involved.
# Usage: sh scripts/zap/scan.sh <mongo-uri> [jar]    Reports: zap-report/ (or ZAP_REPORT_DIR)
set -eu
MONGO_URI="$1"
HERE=$(cd "$(dirname "$0")" && pwd)
OUT="${ZAP_REPORT_DIR:-$PWD/zap-report}"
TMP=$(mktemp -d)
PORT=8099
API="http://localhost:$PORT"
JAR="${2:-$(ls target/vg-ms-*.jar | head -1)}"
mkdir -p "$OUT" /zap/wrk "$TMP/audit"
# It waits for the service to close: the next scan in the same container uses the same port.
PIDS=""
trap 'kill $PIDS 2>/dev/null || true; wait; rm -rf "$TMP"' EXIT

TOKEN=$(python3 "$HERE/prs_zap.py" token "$TMP")
python3 -m http.server 9999 --bind 127.0.0.1 --directory "$TMP/public" >/dev/null 2>&1 &
PIDS="$!"

# Dependencies point to .invalid hosts, so no scan can reach another system.
env SPRING_PROFILES_ACTIVE=dev SERVER_PORT=$PORT SPRING_MONGODB_URI="$MONGO_URI" AUDIT_LOG_DIR="$TMP/audit" \
  KEYCLOAK_ISSUER_URI=http://localhost:9999/realms/PRS KEYCLOAK_JWK_SET_URI=http://localhost:9999/jwks.json \
  KEYCLOAK_SERVER_URL=http://keycloak.invalid KEYCLOAK_TOKEN_URI=http://keycloak.invalid/token \
  KEYCLOAK_ADMIN_CLIENT_SECRET=unused SVC_CLIENT_SECRET=unused \
  SERVICES_AUTH_URL=http://auth.invalid SERVICES_USERS_URL=http://users.invalid SERVICES_PENALTIES_URL=http://penalties.invalid \
  SERVICES_ENTIDADES_URL=http://entities.invalid SERVICES_ALERTAS_URL=http://alerts.invalid SERVICES_INCIDENTES_URL=http://incidents.invalid \
  CLOUDINARY_CLOUD_NAME=unused CLOUDINARY_API_KEY=unused CLOUDINARY_API_SECRET=unused \
  LOGGING_LEVEL_ROOT=WARN LOGGING_LEVEL_USERS=WARN LOGGING_LEVEL_PENALTIES=WARN LOGGING_LEVEL_SECURITY=WARN \
  LOGGING_LEVEL_AUDIT=OFF LOGGING_LEVEL_ORG_SPRINGFRAMEWORK=ERROR \
  java -Xmx256m -jar "$JAR" >"$TMP/service.log" 2>&1 &
PIDS="$PIDS $!"

echo "Starting $JAR"
i=0
until curl -sf "$API/actuator/health" >/dev/null; do
  i=$((i + 1))
  if [ $i -ge 150 ]; then # 5 minutes, for slow computers
    echo "FAILED: the service did not start"
    tail -30 "$TMP/service.log"
    exit 1
  fi
  sleep 2
done

RESULT=0
# scan <name> <extra zap-api-scan.py options>
scan() {
  name=$1
  shift
  echo "=== ZAP test: $name ==="
  rm -f /zap/wrk/responses.json
  cp "$HERE/rules.tsv" "/zap/wrk/rules.tsv"
  code=0
  # -I: warnings are reported but only the rules marked FAIL in rules.tsv stop the pipeline.
  # -silent: no online updates, so the same image always runs the same rules. -Xmx: ZAP would take 1/4 of the memory. ZAP writes zap.out in the current folder.
  (cd "$TMP" && zap-api-scan.py -t "$API/v3/api-docs" -f openapi -I -c rules.tsv --hook="$HERE/prs_zap.py" \
    -z "-silent -Xmx768m" -r "$name.html" -J "$name.json" "$@") >"$TMP/$name.log" 2>&1 || code=$?
  # ZAP closes in the background and locks its home folder until then: the next scan must wait for it.
  while grep -qs 'zap-[0-9].*jar' /proc/[0-9]*/cmdline; do sleep 1; done
  cat "$TMP/$name.log"
  [ $code -eq 0 ] || RESULT=1
  if checked=$(python3 "$HERE/prs_zap.py" check "$name" /zap/wrk/responses.json 2>&1); then
    echo "CHECK: expected API responses OK" >>"$TMP/$name.log"
  else
    echo "CHECK: expected API responses FAILED" >>"$TMP/$name.log"
    RESULT=1
  fi
  echo "$checked"
  cp "/zap/wrk/$name.html" "/zap/wrk/$name.json" "$OUT/" || RESULT=1
}

scan anonymous -S
export ZAP_AUTH_HEADER_VALUE="Bearer $TOKEN" ZAP_AUTH_HEADER_SITE=localhost
scan token

python3 "$HERE/prs_zap.py" junit "$OUT/junit.xml" "ZAP anonymous=$TMP/anonymous.log" "ZAP token=$TMP/token.log"
[ $RESULT -eq 0 ] && echo "ZAP: both tests passed" || echo "ZAP: FAILED, see the messages above and zap-report/"
exit $RESULT
