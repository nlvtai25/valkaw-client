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

if [[ "${1:-}" == "--dry-run" ]]; then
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
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(\.[0-9]+)?$ ]]; then
  echo "error: version must look like 1.0.10 or 1.0.9.1, got '$VERSION'" >&2
  exit 1
fi
# Normalise the tag to include the v prefix once.
TAG="v${VERSION#v}"

# ------------------------------------------------------- jar list + verify

# The seven jars a client release ships: sodium for all four snapshots and
# vulkan for the three that have a VulkanMod build.
jars_for_version() {
  local v="$1"
  printf '%s\n' \
    "valkaw-sodium-1.21.11-$v.jar" \
    "valkaw-sodium-26.1.2-$v.jar" \
    "valkaw-sodium-26.2-$v.jar" \
    "valkaw-sodium-26.3-$v.jar" \
    "valkaw-vulkan-1.21.11-$v.jar" \
    "valkaw-vulkan-26.1.2-$v.jar" \
    "valkaw-vulkan-26.2-$v.jar"
}

verify_jars() {
  local v="$1" ok=1
  while IFS= read -r j; do
    if [[ ! -f "$ROOT/version/$j" ]]; then
      echo "error: expected artifact not found: version/$j" >&2
      ok=0
    fi
  done < <(jars_for_version "$v")
  [[ $ok -eq 1 ]]
}

release_command() {
  local v="$1"
  local -a jarpaths=()
  while IFS= read -r j; do
    jarpaths+=("$ROOT/version/$j")
  done < <(jars_for_version "$v")
  printf '%s\n' "gh release create \"$TAG\" \\"
  for p in "${jarpaths[@]}"; do
    printf '  %s \\\n' "\"$p\""
  done
  printf '  --title \"Valkaw Client v%s\" \\\n' "$v"
  printf '  --notes \"See the release notes on the website. Jars (Fabric): Sodium for 1.21.11 / 26.1.2 / 26.2 / 26.3; VulkanMod for 1.21.11 / 26.1.2 / 26.2.\"\n'
}

# --------------------------------------------------------------- bump versions

SNAPSHOTS=()
for dir in "$ROOT"/[0-9]*; do
  if [[ -d "$dir" && -f "$dir/valkaw-client/gradle.properties" ]]; then
    SNAPSHOTS+=("$dir")
  fi
done
if [[ ${#SNAPSHOTS[@]} -eq 0 ]]; then
  echo "error: no snapshots found under $ROOT" >&2
  exit 1
fi

echo "==> bumping client version to $VERSION in ${#SNAPSHOTS[@]} snapshots"
if [[ $DRY_RUN -eq 1 ]]; then
  echo "==> [dry-run] verifying the seven jars exist for v$VERSION"
  if verify_jars "$VERSION"; then
    echo "==> [dry-run] all seven jars present in version/ — release command would be:"
    release_command "$VERSION"
  else
    echo "==> [dry-run] MISSING jars — this release cannot be created as-is." >&2
    exit 1
  fi
  echo "==> [dry-run] would bump versions, commit, and build all snapshots first."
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

if ! verify_jars "$VERSION"; then
  echo "error: expected artifact(s) missing (see above)" >&2
  exit 1
fi

# --------------------------------------------------------- create GitHub release

echo "==> creating GitHub release $TAG"
RELEASE_JARS=()
while IFS= read -r j; do
  RELEASE_JARS+=("$ROOT/version/$j")
done < <(jars_for_version "$VERSION")
gh release create "$TAG" \
  "${RELEASE_JARS[@]}" \
  --title "Valkaw Client v$VERSION" \
  --notes "See the release notes on the website. Jars (Fabric): Sodium for 1.21.11 / 26.1.2 / 26.2 / 26.3; VulkanMod for 1.21.11 / 26.1.2 / 26.2."

echo "==> done — v$VERSION released. Remember to sync the website (Website/src/data/content.ts) and assets/downloads/latest.json if the launcher changed."
