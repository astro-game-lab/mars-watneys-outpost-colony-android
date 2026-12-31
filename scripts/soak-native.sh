#!/usr/bin/env bash
# Hour-long native transport soak against the isolated, pinned local Colony worker.
# Usage: scripts/soak-native.sh /path/to/pinned/colony/checkout
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
upstream="$(realpath "${1:?Provide a local, packaged 1.5.1 upstream source checkout}")"
test "$(git -C "$upstream" rev-parse HEAD)" = cea3482a444d83e9bb615d4437bee40fde6c2ada || test "$(git -C "$upstream" rev-parse HEAD)" = 9e814d9e913cdb0e7c4fcc28b9e807bf2a095a26
test -d "$upstream/public"
work="$(mktemp -d)"
pid=
cleanup(){ if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true; fi; rm -rf "$work"; }
trap cleanup EXIT
COLONY_SOAK=1 node "$root/tools/native-integration-harness.mjs" "$upstream" "$work/port" > "$work/harness.log" 2>&1 &
pid=$!
for i in $(seq 1 60); do [[ -s "$work/port" ]] && break; kill -0 "$pid" || { cat "$work/harness.log"; exit 1; }; sleep 1; done
export COLONY_SOAK_GATEWAY_PORT="$(cat "$work/port")"
cd "$root"
./gradlew --no-daemon :core:network:test --tests '*GatewaySoakTest' --rerun-tasks
