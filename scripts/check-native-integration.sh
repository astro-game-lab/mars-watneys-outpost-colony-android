#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
revision=02e5ce3be2a5244cf529aa474ff0c6847dc112eb
work="$(mktemp -d)"
pid=
cleanup(){ if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true; fi; rm -rf "$work"; }
trap cleanup EXIT
git -C "$work" init -q
git -C "$work" remote add origin https://github.com/astro-game-lab/mars-watneys-outpost-colony.git
git -C "$work" fetch --depth=1 origin "$revision"
git -C "$work" checkout --detach FETCH_HEAD
test "$(git -C "$work" rev-parse HEAD)" = "$revision"
(cd "$work" && npm ci --ignore-scripts && npm run package)
node "$root/tools/native-integration-harness.mjs" "$work" "$work/native-port" > "$work/native-harness.log" 2>&1 &
pid=$!
for i in $(seq 1 60); do if [[ -s "$work/native-port" ]]; then break; fi; kill -0 "$pid" || { cat "$work/native-harness.log"; exit 1; }; sleep 1; done
export COLONY_LOCAL_GATEWAY_PORT="$(cat "$work/native-port")"
cd "$root"
if ! ./gradlew --no-daemon :core:network:test --tests '*LocalGatewayTest' --rerun-tasks; then
  cat "$work/native-harness.log"
  exit 1
fi
