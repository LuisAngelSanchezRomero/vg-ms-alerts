"""Helpers for scan.sh, run inside the ZAP image (standard library and openssl only).

  prs_zap.py token DIR                   writes DIR/jwks.json and prints a SUPER_ADMIN token signed with a throwaway key
  prs_zap.py check anonymous|token FILE  fails if the scan of that name did not prove what it has to prove
  prs_zap.py junit OUT NAME=LOG...       turns the ZAP console output into JUnit, for the pipeline "Tests" tab

Also loaded by ZAP (--hook): zap_pre_shutdown saves the status of every API response.
"""
import base64
import json
import os
import re
import subprocess
import sys
import time
from urllib.parse import urlsplit
from xml.sax.saxutils import quoteattr

ISSUER = "http://localhost:9999/realms/PRS"
# The only routes that SecurityConfig opens without a token.
PUBLIC = re.compile(r"^/(actuator/(health|info)|v3/api-docs|swagger-ui|api/v1/municipalities/public/)")


def b64(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def openssl(*args, data=None):
    return subprocess.run(["openssl", *args], input=data, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, check=True).stdout


def token(directory):
    key = os.path.join(directory, "key.pem")
    openssl("genrsa", "-out", key, "2048")
    modulus = bytes.fromhex(openssl("rsa", "-in", key, "-noout", "-modulus").decode().strip().split("=")[1])
    os.makedirs(os.path.join(directory, "public"), exist_ok=True)
    with open(os.path.join(directory, "public", "jwks.json"), "w") as out:
        json.dump({"keys": [{"kty": "RSA", "kid": "zap", "use": "sig", "alg": "RS256", "n": b64(modulus), "e": "AQAB"}]}, out)
    now = int(time.time())
    claims = {"iss": ISSUER, "aud": ["prs-api"], "sub": "00000000", "azp": "zap", "uid": "65a1b2c3d4e5f6a7b8c9d0e1",
              "iat": now, "exp": now + 7200, "realm_access": {"roles": ["SUPER_ADMIN"]}}
    signed = ".".join(b64(json.dumps(part).encode()) for part in ({"alg": "RS256", "typ": "JWT", "kid": "zap"}, claims))
    print(signed + "." + b64(openssl("dgst", "-sha256", "-sign", key, data=signed.encode())))


def zap_pre_shutdown(zap):
    """ZAP hook: one [method, path, status] per request sent to the API."""
    seen, start = [], 0
    while True:
        messages = zap.core.messages(start=start, count=500)
        if not messages:
            break
        start += len(messages)
        for message in messages:
            method, url = message["requestHeader"].split(" ", 2)[:2]
            status = re.match(r"HTTP/\S+ (\d+)", message["responseHeader"])
            path = urlsplit(url).path
            # Status 0: a node of the ZAP site tree that was never sent.
            if status and int(status[1]) and path.startswith("/api/"):
                seen.append([method, path, int(status[1])])
    with open("/zap/wrk/responses.json", "w") as out:
        json.dump(seen, out)


def check(scan, path):
    with open(path) as source:
        seen = json.load(source)
    counts = {}
    for _, _, status in seen:
        counts[status] = counts.get(status, 0) + 1
    print("API responses by status: " + (", ".join(f"{k}={v}" for k, v in sorted(counts.items())) or "none"))
    if scan == "anonymous":
        # Broken access control: without a token, a protected route must answer 401 and nothing else.
        wrong = sorted({f"{m} {p} -> {s}" for m, p, s in seen if s != 401 and not PUBLIC.match(p)})
        problem = wrong and "Protected routes that did not answer 401:\n  " + "\n  ".join(wrong[:20])
    else:
        # If every request were rejected, the active scan would pass without testing any code.
        problem = not any(200 <= s < 300 for s in counts) and "No request was accepted: the token or the service is wrong"
    if problem or not seen:
        sys.exit("FAILED: " + (problem or "ZAP sent no API request"))
    print("OK")


def junit(out, scans):
    suites = []
    for scan in scans:
        name, log = scan.split("=", 1)
        with open(log) as source:
            # The name of a rule never starts with a digit; the totals line ("FAIL-NEW: 0 ...") does.
            lines = [re.match(r"(PASS|WARN-NEW|FAIL-NEW|CHECK): (\D.*)", line.strip()) for line in source]
        cases = []
        for result, rule in (line.groups() for line in lines if line):
            detail = ""
            if result == "FAIL-NEW" or (result == "CHECK" and not rule.endswith("OK")):
                detail = f"<failure message={quoteattr(rule)}/>"
            elif result == "WARN-NEW":
                detail = "<system-out>Warning: see the HTML report</system-out>"
            cases.append(f"<testcase classname={quoteattr(name)} name={quoteattr(rule)}>{detail}</testcase>")
        failures = sum("<failure" in case for case in cases)
        suites.append(f'<testsuite name={quoteattr(name)} tests="{len(cases)}" failures="{failures}">{"".join(cases)}</testsuite>')
    with open(out, "w") as target:
        target.write('<?xml version="1.0" encoding="UTF-8"?><testsuites>' + "".join(suites) + "</testsuites>")


if __name__ == "__main__":
    command, *arguments = sys.argv[1:]
    if command == "token":
        token(arguments[0])
    elif command == "check":
        check(arguments[0], arguments[1])
    elif command == "junit":
        junit(arguments[0], arguments[1:])
