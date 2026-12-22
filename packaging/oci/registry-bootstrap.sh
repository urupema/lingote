#!/bin/sh
set -eu

if [ -z "${NEXUS_ADMIN_PASSWORD:-}" ]; then
  echo 'initial admin password is required' >&2
  exit 64
fi

NEXUS_URL=${NEXUS_URL:-http://lingote.lingote.svc:8081}
umask 077
netrc=$(mktemp)
trap 'rm -f "$netrc"' EXIT HUP INT TERM
printf 'default login admin password %s\n' "$NEXUS_ADMIN_PASSWORD" > "$netrc"
unset NEXUS_ADMIN_PASSWORD

request() {
  curl --netrc-file "$netrc" --fail --silent --show-error --max-time 10 "$@"
}

attempt=0
until request "$NEXUS_URL/service/rest/v1/status" >/dev/null 2>&1; do
  attempt=$((attempt + 1))
  if [ "$attempt" -ge 60 ]; then
    echo 'Lingote REST API did not become ready' >&2
    exit 1
  fi
  sleep 5
done

request --request PUT \
  --header 'Content-Type: application/json' \
  --data '["NexusAuthenticatingRealm","NexusAuthorizingRealm","DockerToken"]' \
  "$NEXUS_URL/service/rest/v1/security/realms/active" >/dev/null

repository_url="$NEXUS_URL/service/rest/v1/repositories/docker/hosted/lingote"
status=$(curl --netrc-file "$netrc" --silent --show-error --max-time 10 \
  --output /dev/null --write-out '%{http_code}' "$repository_url")

if [ "$status" = 404 ]; then
  request --request POST \
    --header 'Content-Type: application/json' \
    --data-binary @- \
    "$NEXUS_URL/service/rest/v1/repositories/docker/hosted" >/dev/null <<'JSON'
{
  "name": "lingote",
  "online": true,
  "storage": {
    "blobStoreName": "default",
    "strictContentTypeValidation": true,
    "writePolicy": "ALLOW"
  },
  "docker": {
    "v1Enabled": false,
    "forceBasicAuth": false,
    "httpPort": 5000
  }
}
JSON
elif [ "$status" = 200 ]; then
  request --request PUT \
    --header 'Content-Type: application/json' \
    --data-binary @- \
    "$repository_url" >/dev/null <<'JSON'
{
  "name": "lingote",
  "online": true,
  "storage": {
    "blobStoreName": "default",
    "strictContentTypeValidation": true,
    "writePolicy": "ALLOW"
  },
  "docker": {
    "v1Enabled": false,
    "forceBasicAuth": false,
    "httpPort": 5000
  }
}
JSON
else
  echo "could not read Docker repository configuration (HTTP $status)" >&2
  exit 1
fi

echo 'Lingote Docker hosted repository is configured'
