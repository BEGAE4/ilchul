#!/usr/bin/env bash
set -euo pipefail
REPO_OWNER=$1
GIT_SHA=$2
PROJECT_PATH="/home/begae/ilchul"
ILCHUL_NGINX="ilchul-nginx"
cd "$PROJECT_PATH"
sudo -n /usr/local/sbin/ilchul-vault-preflight

TARGET_ENV=$(tr -d '[:space:]' < target_environment.txt)
CURRENT_ENV=$(tr -d '[:space:]' < previous_environment.txt)
case "$TARGET_ENV:$CURRENT_ENV" in blue:green|green:blue) ;; *) exit 1 ;; esac
ACTIVE_CONFIG="$PROJECT_PATH/nginx/runtime/active.conf"

activate_environment() {
  active_environment=$1
  source_config="$PROJECT_PATH/nginx/upstreams/${active_environment}.conf"
  install -m 0644 "$source_config" "${ACTIVE_CONFIG}.new"
  mv "${ACTIVE_CONFIG}.new" "$ACTIVE_CONFIG"
  docker exec "$ILCHUL_NGINX" nginx -t || return 1
  docker exec "$ILCHUL_NGINX" nginx -s reload || return 1
}

if ! activate_environment "$TARGET_ENV"; then
  echo "Nginx config switch failed; restoring ${CURRENT_ENV}"
  activate_environment "$CURRENT_ENV"
  exit 1
fi

if ! bash scripts/smoke-deployment.sh https://il-chul.com; then
  echo "Smoke test failed; restoring ${CURRENT_ENV}"
  activate_environment "$CURRENT_ENV"
  exit 1
fi

echo "$TARGET_ENV" > current_environment.txt
echo 'Previous color retained until the next deployment.'

if [ -f .deploy-image-state.tsv ]; then
  bash scripts/prune-deployment-images.sh cleanup \
    .deploy-image-state.tsv \
    "ghcr.io/${REPO_OWNER}/ilchul-backend=ilchul-backend-${TARGET_ENV}" \
    "ghcr.io/${REPO_OWNER}/ilchul-frontend=ilchul-frontend-${TARGET_ENV}"
else
  echo 'Image cleanup skipped: no previous deployment state.'
fi

sudo -n /usr/local/sbin/ilchul-vault-deployment accept "$GIT_SHA"
