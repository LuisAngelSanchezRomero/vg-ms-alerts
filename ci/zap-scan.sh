#!/bin/sh
# Only scan the disposable alerts container and its disposable MongoDB.
set -eu
suffix="${CI_JOB_ID:-$$}"
network="alerts-zap-$suffix"
app="alerts-zap-app-$suffix"
db="alerts-zap-db-$suffix"
image="alerts-zap-local:$suffix"
cleanup() {
  docker rm -f "$app" "$db" >/dev/null 2>&1 || true
  docker network rm "$network" >/dev/null 2>&1 || true
  docker image rm "$image" >/dev/null 2>&1 || true
}
trap cleanup EXIT INT TERM
mkdir -p "$PWD/target/zap"
cp ci/zap-policy.conf "$PWD/target/zap/zap-policy.conf"
chmod 777 "$PWD/target/zap"
report_dir="$PWD/target/zap"
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) report_dir="$(cygpath -m "$report_dir")"; export MSYS_NO_PATHCONV=1 ;;
esac
docker network create "$network" >/dev/null
docker build -t "$image" .
docker run -d --name "$db" --network "$network" --network-alias mongo mongo:7 >/dev/null
docker run -d --name "$app" --network "$network" --network-alias alerts \
  -e SPRING_PROFILES_ACTIVE=dev -e SERVER_PORT=9006 \
  -e SPRING_DATA_MONGODB_URI=mongodb://mongo:27017/zap_alerts \
  -e KEYCLOAK_ISSUER_URI=http://keycloak:8090/realms/PRS \
  -e KEYCLOAK_JWK_SET_URI=http://keycloak:8090/realms/PRS/protocol/openid-connect/certs \
  -e SERVICES_INCIDENTES_URL=http://incidents:9003 "$image" >/dev/null
ready=0
for i in $(seq 1 60); do
  if docker run --rm --network "$network" curlimages/curl:8.12.1 -fsS http://alerts:9006/api/v1/health >/dev/null 2>&1; then ready=1; break; fi
  sleep 2
done
if [ "$ready" -ne 1 ]; then docker logs "$app"; echo 'Alerts did not start' >&2; exit 1; fi
# -I permits warnings but preserves errors; active scan runs only on the disposable database.
status=0
docker run --rm --network "$network" -v "$report_dir:/zap/wrk:rw" ghcr.io/zaproxy/zaproxy:stable \
  zap-baseline.py -t http://alerts:9006/api/v1/health -c zap-policy.conf -I -r baseline.html -J baseline.json || status=$?
docker run --rm --network "$network" -v "$report_dir:/zap/wrk:rw" ghcr.io/zaproxy/zaproxy:stable \
  zap-api-scan.py -t http://alerts:9006/v3/api-docs -f openapi -c zap-policy.conf -I -r api.html -J api.json || status=$?
exit "$status"
