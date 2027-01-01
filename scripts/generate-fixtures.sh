#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
revision=b4249744ca32fcd0bfdeb7c6d767b45cab5c4508
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
git -C "$work" init -q
git -C "$work" remote add origin https://github.com/astro-game-lab/mars-watneys-outpost-colony.git
git -C "$work" fetch --depth=1 origin "$revision"
git -C "$work" checkout --detach FETCH_HEAD
test "$(git -C "$work" rev-parse HEAD)" = "$revision"
node "$root/tools/export-public-fixtures.mjs" "$work" "$work/fixtures" "$revision"
cmp <(node -p 'JSON.stringify(require(process.argv[1]).fixtures)' "$work/fixtures/manifest.json") <(node -p 'JSON.stringify(require(process.argv[1]).fixtures)' "$root/core/protocol/src/test/resources/manifest.json")
cp "$work"/fixtures/public-fixtures-*.json.gz "$root/core/protocol/src/test/resources/"
mkdir -p "$root/core/render/src/test/resources"
node "$root/tools/export-render-fixtures.mjs" "$work" "$root/core/protocol/src/test/resources" "$root/core/render/src/test/resources/render-reference.json"
