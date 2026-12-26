#!/bin/sh
set -eu

if [ -z "${NEXUS_ADMIN_PASSWORD:-}" ]; then
  echo 'initial admin password is required' >&2
  exit 64
fi

NEXUS_URL=${NEXUS_URL:-http://lingote.lingote.svc:8081}
auth_check_url="$NEXUS_URL/service/rest/v1/repositories"
NEXUS_INITIAL_ADMIN_PASSWORD=${NEXUS_INITIAL_ADMIN_PASSWORD:-$NEXUS_ADMIN_PASSWORD}
umask 077
netrc=$(mktemp)
password_file=$(mktemp)
trap 'rm -f "$netrc" "$password_file"' EXIT HUP INT TERM
set_password() {
  printf 'default login admin password %s\n' "$1" > "$netrc"
}
set_password "$NEXUS_INITIAL_ADMIN_PASSWORD"

request() {
  curl --netrc-file "$netrc" --fail --silent --show-error --max-time 10 "$@"
}

attempt=0
current_password=
while [ -z "$current_password" ]; do
  if request "$auth_check_url" >/dev/null 2>&1; then
    current_password=$NEXUS_INITIAL_ADMIN_PASSWORD
    break
  fi
  set_password "$NEXUS_ADMIN_PASSWORD"
  if request "$auth_check_url" >/dev/null 2>&1; then
    current_password=$NEXUS_ADMIN_PASSWORD
    break
  fi
  set_password "$NEXUS_INITIAL_ADMIN_PASSWORD"
  attempt=$((attempt + 1))
  if [ "$attempt" -ge 60 ]; then
    echo 'Lingote REST API did not become ready' >&2
    exit 1
  fi
  sleep 5
done

# Nexus generates the first admin password in its data directory. On first
# boot, move the account to the SOPS-managed password so Forja keeps a stable
# credential. On later boots the generated file is stale, so fall back to the
# managed password before doing any registry setup.
if [ "$current_password" != "$NEXUS_ADMIN_PASSWORD" ]; then
  printf '%s' "$NEXUS_ADMIN_PASSWORD" > "$password_file"
  set_password "$current_password"
  request --request PUT --header 'Content-Type: text/plain' \
    --data-binary "@$password_file" \
    "$NEXUS_URL/service/rest/v1/security/users/admin/change-password" >/dev/null
fi
set_password "$NEXUS_ADMIN_PASSWORD"
unset NEXUS_INITIAL_ADMIN_PASSWORD
unset NEXUS_ADMIN_PASSWORD

ensure_repository() {
  api=$1
  name=$2
  url="$NEXUS_URL/service/rest/v1/repositories/$api/$name"
  cat > "$password_file"
  status=$(curl --netrc-file "$netrc" --silent --show-error --max-time 10 \
    --output /dev/null --write-out '%{http_code}' "$url")
  if [ "$status" = 404 ]; then
    request --request POST --header 'Content-Type: application/json' \
      --data-binary "@$password_file" "$NEXUS_URL/service/rest/v1/repositories/$api" >/dev/null
  elif [ "$status" = 200 ]; then
    request --request PUT --header 'Content-Type: application/json' \
      --data-binary "@$password_file" "$url" >/dev/null
  else
    echo "could not read $name repository configuration (HTTP $status)" >&2
    exit 1
  fi
}

ensure_optional_repository() {
  api=$1
  name=$2
  format=${api%%/*}
  url="$NEXUS_URL/service/rest/v1/repositories/$api/$name"
  create_url="$NEXUS_URL/service/rest/v1/repositories/$api"
  cat > "$password_file"
  status=$(curl --netrc-file "$netrc" --silent --show-error --max-time 10 \
    --output /dev/null --write-out '%{http_code}' "$url")
  if [ "$status" = 404 ]; then
    status=$(curl --netrc-file "$netrc" --silent --show-error --max-time 10 \
      --request POST --header 'Content-Type: application/json' \
      --data-binary "@$password_file" --output /dev/null --write-out '%{http_code}' \
      "$create_url")
    if [ "$status" = 404 ]; then
      echo "$format hosted repository recipe is unavailable; skipping"
      return
    fi
    case "$status" in
      200|201|202|204) return ;;
      *) echo "could not create $name repository (HTTP $status)" >&2; exit 1 ;;
    esac
  elif [ "$status" = 200 ]; then
    request --request PUT --header 'Content-Type: application/json' \
      --data-binary "@$password_file" "$url" >/dev/null
  else
    echo "could not read $name repository configuration (HTTP $status)" >&2
    exit 1
  fi
}

# Keep unauthenticated clients out of both REST and Docker endpoints. The
# project-scoped Forja users are the only credentials used for Docker clients.
request --request PUT \
  --header 'Content-Type: application/json' \
  --data-binary @- \
  "$NEXUS_URL/service/rest/v1/security/anonymous" >/dev/null <<'JSON'
{
  "enabled": false,
  "userId": "anonymous",
  "realmName": "NexusAuthorizingRealm"
}
JSON

ensure_repository docker/hosted lingote <<'JSON'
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
    "forceBasicAuth": true,
    "httpPort": 5000
  }
}
JSON
ensure_optional_repository npm/proxy npm-proxy <<'JSON'
{
  "name": "npm-proxy",
  "online": true,
  "storage": { "blobStoreName": "default", "strictContentTypeValidation": true },
  "proxy": { "remoteUrl": "https://registry.npmjs.org/", "contentMaxAge": 1440, "metadataMaxAge": 1440 },
  "negativeCache": { "enabled": true, "timeToLive": 1440 },
  "httpClient": { "blocked": false, "autoBlock": true },
  "npm": { "removeNonCataloged": false }
}
JSON
ensure_optional_repository npm/group npm-public <<'JSON'
{
  "name": "npm-public",
  "online": true,
  "storage": { "blobStoreName": "default", "strictContentTypeValidation": true },
  "group": { "memberNames": ["npm-proxy"] }
}
JSON
ensure_optional_repository pypi/proxy pypi-proxy <<'JSON'
{
  "name": "pypi-proxy",
  "online": true,
  "storage": { "blobStoreName": "default", "strictContentTypeValidation": true },
  "proxy": { "remoteUrl": "https://pypi.org/", "contentMaxAge": 1440, "metadataMaxAge": 1440 },
  "negativeCache": { "enabled": true, "timeToLive": 1440 },
  "httpClient": { "blocked": false, "autoBlock": true }
}
JSON
ensure_optional_repository pypi/group pypi-public <<'JSON'
{
  "name": "pypi-public",
  "online": true,
  "storage": { "blobStoreName": "default", "strictContentTypeValidation": true },
  "group": { "memberNames": ["pypi-proxy"] }
}
JSON

echo 'Lingote registry bootstrap complete'
