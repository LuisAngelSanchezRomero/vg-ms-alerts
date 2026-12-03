#!/bin/sh
# Runs scan.sh (the same file as scripts/zap/scan.sh in each service) for the three services. See docker-compose.yml.
trap 'touch /work/done' EXIT # stops Mongo
trap 'exit 130' INT TERM
export PYTHONDONTWRITEBYTECODE=1
cd /tmp || exit 1
SUMMARY=""
FAILED=0
for service in users penalties municipalities; do
  echo
  echo "##### vg-ms-$service #####"
  if ZAP_REPORT_DIR="/report/$service" sh /scripts/scan.sh "mongodb://mongo:27017/zap_$service" "/work/vg-ms-$service.jar"; then
    SUMMARY="$SUMMARY
  vg-ms-$service: PASSED"
  else
    SUMMARY="$SUMMARY
  vg-ms-$service: FAILED"
    FAILED=1
  fi
done
echo
echo "SUMMARY$SUMMARY"
echo "Open the reports in zap-report/<service>/anonymous.html and token.html"
exit $FAILED
