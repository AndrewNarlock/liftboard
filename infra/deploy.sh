#!/usr/bin/env bash
#
# Deploys one version of LiftBoard on the production server and rolls back if it is unhealthy.
#
# Usage (run on the server, from the directory that holds docker-compose.prod.yml and .env):
#   ./deploy.sh ghcr.io/OWNER/liftboard-api@sha256:DIGEST
#
# What it does:
#   1. Pulls the new image.
#   2. Starts it. The API applies database migrations as it starts, before it serves traffic.
#   3. Waits for every container to report healthy and for the public health endpoint to answer.
#   4. If anything fails, restarts the previous image and exits with an error.
#
# Migrations must stay backward compatible (docs/PLAN.md section 9), so the previous version
# still works against the newer schema after a rollback.

set -Eeuo pipefail

readonly COMPOSE_FILE="docker-compose.prod.yml"
readonly STATE_FILE=".deployed-image"
readonly WAIT_SECONDS="${LIFTBOARD_DEPLOY_WAIT_SECONDS:-240}"

log() { printf '%s  %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*"; }
fail() { log "ERROR: $*" >&2; exit 1; }

compose() { docker compose -f "$COMPOSE_FILE" "$@"; }

# Starts the stack with the given image and waits until it is healthy.
start_and_verify() {
  local image="$1"
  export LIFTBOARD_IMAGE="$image"
  compose pull --quiet api worker || return 1
  compose up --detach --remove-orphans --wait --wait-timeout "$WAIT_SECONDS" || return 1
  # Containers are healthy; now prove the real endpoint answers, database included.
  compose exec -T api wget -q -O /dev/null http://127.0.0.1:8080/api/v1/health || return 1
}

main() {
  [[ $# -eq 1 ]] || fail "usage: $0 <image-reference>"
  local new_image="$1"
  [[ "$new_image" =~ ^[a-z0-9./_-]+(:[A-Za-z0-9._-]+)?(@sha256:[a-f0-9]{64})?$ ]] \
    || fail "'$new_image' does not look like an image reference"

  cd "$(dirname "${BASH_SOURCE[0]}")"
  [[ -f "$COMPOSE_FILE" ]] || fail "$COMPOSE_FILE not found in $(pwd)"
  [[ -f .env ]] || fail ".env not found in $(pwd); see .env.example in the repository"

  local env_mode
  env_mode="$(stat -c '%a' .env)"
  [[ "$env_mode" == "600" || "$env_mode" == "400" ]] \
    || fail ".env must be readable by its owner only (chmod 600 .env); it is $env_mode"

  local previous_image=""
  [[ -f "$STATE_FILE" ]] && previous_image="$(<"$STATE_FILE")"

  log "Deploying $new_image (current: ${previous_image:-none})"
  if start_and_verify "$new_image"; then
    printf '%s\n' "$new_image" > "$STATE_FILE"
    docker image prune --force --filter "until=168h" > /dev/null || true
    log "Deployed $new_image"
    return 0
  fi

  log "New version is not healthy. Recent API logs:"
  compose logs --no-color --tail 50 api || true

  if [[ -z "$previous_image" ]]; then
    fail "deploy failed and there is no previous version to roll back to"
  fi

  log "Rolling back to $previous_image"
  if start_and_verify "$previous_image"; then
    fail "deploy failed; rolled back to $previous_image"
  fi
  fail "deploy failed AND rollback failed; the site may be down. See docs/runbooks/deploy.md"
}

main "$@"
