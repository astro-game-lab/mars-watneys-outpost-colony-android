#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
revision=02e5ce3be2a5244cf529aa474ff0c6847dc112eb
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
git -C "$work" init -q
git -C "$work" remote add origin https://github.com/astro-game-lab/mars-watneys-outpost-colony.git
git -C "$work" fetch --depth=1 origin "$revision"
git -C "$work" checkout --detach FETCH_HEAD
test "$(git -C "$work" rev-parse HEAD)" = "$revision"
node "$root/tools/export-public-fixtures.mjs" "$work" "$work/fixtures" "$revision"
cmp "$work/fixtures/manifest.json" "$root/core/protocol/src/test/resources/manifest.json"
cp "$work"/fixtures/public-fixtures-*.json.gz "$root/core/protocol/src/test/resources/"
mkdir -p "$root/core/render/src/test/resources"
node "$root/tools/export-render-fixtures.mjs" "$work" "$root/core/protocol/src/test/resources" "$root/core/render/src/test/resources/render-reference.json"

# The same exact upstream owns approved artwork bytes and native guide data.
if [[ -d "$work/assets/discovery" ]]; then
  node "$root/tools/export-discovery-guides.mjs" "$work" "$root/core/protocol/src/test/resources" "$work/native-discovery-guides" "$work/mission-reference.json"
  cmp "$work/mission-reference.json" "$root/app/src/main/assets/colony/mission-reference.json"
  for file in costs.json instructions.json; do
    cmp "$work/native-discovery-guides/$file" "$root/app/src/main/assets/colony/discovery/$file"
  done
  for file in "$root/app/src/main/assets/colony/discovery/"*.png; do
    cmp "$file" "$work/assets/discovery/$(basename "$file")"
  done
fi
