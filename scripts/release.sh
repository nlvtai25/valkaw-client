#!/usr/bin/env bash
# Release a new Valkaw client version end-to-end:
#   1. bump the client version in every snapshot's gradle.properties
#   2. build all snapshots (sodium + vulkan where available)
#   3. commit the version bump
#   4. create a GitHub release v<version> and attach the 7 jars
#
# Usage:
#   ./scripts/release.sh 1.0.10          # explicit version
#   ./scripts/release.sh                  # prompt: Yes (patch bump) / No / Custom
#   ./scripts/release.sh --dry-run        # print what would happen, change nothing
#
# Run from anywhere; paths are resolved relative to this file.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DRY_RUN=0

if [[ "$1" == "--dry-run" ]]; then
  DRY_RUN=1
  shift
fi

# ---------------------------------------------------------------- version input

current_version() {
  sed -n 's/^version=//p' "$ROOT/26.2/valkaw-client/gradle.properties" | head -1
}

bump_patch() {
  # 1.0.8 -> 1.0.9 ; 1.0.9.1 -> 1.0.9.2
  local v="$1" base tail n
  base="${v%%.*}.${v#*.}"
  tail="${base##*.}"; base="${base%.*}"
  n=$((tail + 1))
  echo "${base}.${n}"
}

prompt_version() {
  local cur new choice
  cur="$(current_version)"
  new="$(bump_patch "$cur")"
  printf 'Current client version: %s\n' "$cur"
  printf 'Proposed patch bump:    %s\n' "$new"
  while :; do
    read -r -p 'Bump version? [Yes/No/Custom] ' choice
    case "${choice,,}" in
      y|yes) echo "$new"; return ;;
      n|no)  echo ''; return ;;
      c|custom) read -r -p 'Enter version: ' choice; echo "$choice"; return ;;
      *) echo "Please answer Yes, No or Custom." ;;
    esac
  done
}

VERSION="${1:-}"
if [[ -z "$VERSION" ]]; then
  VERSION="$(prompt_version)"
fi
if [[ -z "$VERSION" ]]; then
  echo "Release cancelled — no version chosen."
  exit 0
fi
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "error: version must look like 1.0.10, got '$VERSION'" >&2
  exit 1
fi
# Normalise the tag to include the v prefix once.
TAG="v${VERSION#v}"

# --------------------------------------------------------------- bump versions

SNAPSHOTS=()
for dir in "$ROOT"/[0-9]*/; do
  [[ -f "$dir/valkaw-client/gradle.properties" ]] && SNAPSHOTS+=("${dir%/valkaw-client}")
done
if [[ ${#SNAPSHOTS[@]} -eq 0 ]]; then
  echo "error: no snapshots found under $ROOT" >&2
  exit 1
fi

echo "==> bumping client version to $VERSION in ${#SNAPSHOTS[@]} snapshots"
if [[ $DRY_RUN -eq 1 ]]; then
  echo "==> [dry-run] would bump versions, commit, build all snapshots, then create release $TAG"
  exit 0
fi

for snap in "${SNAPSHOTS[@]}"; do
  props="$snap/valkaw-client/gradle.properties"
  sed -i "s/^version=.*/version=$VERSION/" "$props"
done

# -------------------------------------------------------------- commit the bump

git -C "$ROOT" add "${SNAPSHOTS[@]/%/\/valkaw-client\/gradle.properties}"
git -C "$ROOT" -c user.name=nlvtai25 -c user.email=nlvtai25@users.noreply.github.com commit \
  -m "build(client): release v$VERSION" >/dev/null
echo "==> committed version bump"

# ---------------------------------------------------------------- build clients

# Reuse build-version.sh's JDK detection by delegating to build-all.sh.
"$ROOT/scripts/build-all.sh" --clients

# --------------------------------------------------- verify the expected jars

JARS=(
  "valkaw-sodium-1.21.11-$VERSION.jar"
  "valkaw-sodium-26.1.2-$VERSION.jar"
  "valkaw-sodium-26.2-$VERSION.jar"
  "valkaw-sodium-26.3-$VERSION.jar"
  "valkaw-vulkan-1.21.11-$VERSION.jar"
  "valkaw-vulkan-26.1.2-$VERSION.jar"
  "valkaw-vulkan-26.2-$VERSION.jar"
)
for j in "${JARS[@]}"; do
  if [[ ! -f "$ROOT/version/$j" ]]; then
    echo "error: expected artifact not found: version/$j" >&2
    exit 1
  fi
done

# --------------------------------------------------------- create GitHub release

echo "==> creating GitHub release $TAG"
gh release create "$TAG" \
  "${JARS[@]/#/$ROOT/version/}" \
  --title "Valkaw Client v$VERSION" \
  --notes "See the release notes on the website. Jars (Fabric): Sodium for 1.21.11 / 26.1.2 / 26.2 / 26.3; VulkanMod for 1.21.11 / 26.1.2 / 26.2."

echo "==> done — v$VERSION released. Remember to sync the website (Website/src/data/content.ts) and assets/downloads/latest.json if the launcher changed."
