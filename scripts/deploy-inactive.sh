#!/usr/bin/env bash
set -euo pipefail
REPO_OWNER=$1
GIT_SHA=$2
ACTOR=$3
PROJECT_PATH="/home/begae/ilchul"
cd "$PROJECT_PATH"

sudo -n /usr/local/sbin/ilchul-vault-preflight
# Only allowlisted non-secret values; never source a production .env in the shell.
export COMPOSE_ENV_FILES=/etc/ilchul/runtime-public.env
export FRONTEND_IMAGE="ghcr.io/${REPO_OWNER}/ilchul-frontend:${GIT_SHA}"
export BACKEND_IMAGE="ghcr.io/${REPO_OWNER}/ilchul-backend:${GIT_SHA}"

if [ ! -f current_environment.txt ]; then
  echo 'Active color is unknown; deployment blocked.'
  exit 1
fi

CURRENT_ENV=$(tr -d '[:space:]' < current_environment.txt)
case "$CURRENT_ENV" in blue|green) ;; *) exit 1 ;; esac
if [ "$CURRENT_ENV" = "blue" ]; then
  TARGET_ENV="green"
else
  TARGET_ENV="blue"
fi

echo "$TARGET_ENV" > target_environment.txt
echo "$CURRENT_ENV" > previous_environment.txt

registry_config=$(mktemp -d)
trap 'rm -rf -- "$registry_config"' EXIT
docker --config "$registry_config" login ghcr.io -u "$ACTOR" --password-stdin

docker network inspect shared-infra >/dev/null

# MinIO policy/account administration is a separately reviewed host operation.
# Reload never stops dependent apps; a failed fetch retains the last generation.
sudo -n systemctl reload ilchul-secrets.service

install -d -m 0755 nginx/runtime
install -m 0644 "nginx/upstreams/${CURRENT_ENV}.conf" nginx/runtime/active.conf.new
mv nginx/runtime/active.conf.new nginx/runtime/active.conf
docker compose -f docker-compose.nginx.yml config --quiet
docker compose -f docker-compose.nginx.yml pull
docker compose -f docker-compose.nginx.yml up -d

for attempt in $(seq 1 30); do
  GATEWAY_HEALTH=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' ilchul-nginx)
  if [ "$GATEWAY_HEALTH" = "healthy" ]; then
    break
  fi
  if [ "$attempt" -eq 30 ]; then
    echo 'Gateway failed health validation; inspect restricted host logs.'
    exit 1
  fi
  echo "Waiting for Ilchul Nginx gateway: ${GATEWAY_HEALTH} (${attempt}/30)"
  sleep 2
done

docker exec ilchul-nginx nginx -t
docker exec ilchul-nginx nginx -s reload
curl --fail --silent --show-error \
  --retry 10 \
  --retry-delay 1 \
  --retry-connrefused \
  -H "Host: il-chul.com" \
  -H "X-Real-IP: 127.0.0.1" \
  -H "X-Forwarded-For: 127.0.0.1" \
  -H "X-Forwarded-Proto: https" \
  http://127.0.0.1:18090/intro >/dev/null

CURRENT_BACKEND_CONTAINER="ilchul-backend-${CURRENT_ENV}"
CURRENT_FRONTEND_CONTAINER="ilchul-frontend-${CURRENT_ENV}"
if docker inspect "$CURRENT_BACKEND_CONTAINER" "$CURRENT_FRONTEND_CONTAINER" >/dev/null 2>&1; then
  bash scripts/prune-deployment-images.sh snapshot \
    .deploy-image-state.tsv \
    "ghcr.io/${REPO_OWNER}/ilchul-backend=$CURRENT_BACKEND_CONTAINER" \
    "ghcr.io/${REPO_OWNER}/ilchul-frontend=$CURRENT_FRONTEND_CONTAINER"
else
  rm -f .deploy-image-state.tsv
  echo 'One or more previous color containers are absent; image cleanup state was not created.'
fi

docker compose -f "docker-compose.${TARGET_ENV}.yml" config --quiet
docker --config "$registry_config" compose -f "docker-compose.${TARGET_ENV}.yml" pull
sudo -n /usr/local/sbin/ilchul-vault-migrate "$BACKEND_IMAGE"
docker compose -f "docker-compose.${TARGET_ENV}.yml" up -d

BACKEND_CONTAINER="ilchul-backend-${TARGET_ENV}"
FRONTEND_CONTAINER="ilchul-frontend-${TARGET_ENV}"
for attempt in $(seq 1 30); do
  BACKEND_HEALTH=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$BACKEND_CONTAINER")
  FRONTEND_HEALTH=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$FRONTEND_CONTAINER")
  if [ "$BACKEND_HEALTH" = "healthy" ] && [ "$FRONTEND_HEALTH" = "healthy" ] \
    && docker exec "$BACKEND_CONTAINER" sh -lc 'wget --quiet --spider "http://127.0.0.1:${SERVER_PORT}/actuator/health"' \
    && docker exec "$FRONTEND_CONTAINER" sh -lc 'wget --quiet --spider "http://127.0.0.1:${PORT}/intro"' \
    && docker exec "$BACKEND_CONTAINER" sh -ec 'wget -qO- "http://127.0.0.1:${SERVER_PORT}/api/region"' \
       | jq -e '(.regions | type) == "array" and (.regions | length) > 0' >/dev/null; then
    exit 0
  fi
  echo "Waiting for ${TARGET_ENV}: backend=${BACKEND_HEALTH}, frontend=${FRONTEND_HEALTH} (${attempt}/30)"
  sleep 5
done

docker compose -f "docker-compose.${TARGET_ENV}.yml" ps
echo 'Target failed health validation; inspect restricted host logs.'
exit 1
