#!/usr/bin/env bash
#
# Releases skraper: Maven Central (skrapers) + git tag + GitHub release with the CLI and MCP jars.
#
#   .github/scripts/release.sh <version> <next-snapshot> [notes-file]
#   .github/scripts/release.sh 0.15.0 0.16.0-SNAPSHOT release-notes.md
#
# Runs locally: it needs the GPG signing key, the `central` server credentials in ~/.m2/settings.xml
# and an authenticated `gh` with push access. Without a notes file GitHub generates the notes.
#
# Every step checks whether it is already done, so a failed or interrupted release is finished by
# running the same command again.
set -euo pipefail

main() {
  VERSION="${1:?usage: release.sh <version> <next-snapshot> [notes-file]}"
  NEXT="${2:?usage: release.sh <version> <next-snapshot> [notes-file]}"
  NOTES="${3:-}"
  REPO="sokomishalov/skraper"
  CENTRAL_POM="https://repo1.maven.org/maven2/ru/sokomishalov/skraper/skrapers/${VERSION}/skrapers-${VERSION}.pom"

  cd "$(git rev-parse --show-toplevel)"

  step() { printf '\n==> %s\n' "$*"; }
  revision() { sed -n 's#.*<revision>\(.*\)</revision>.*#\1#p' pom.xml | head -1; }
  set_revision() { sed -i.bak "s#<revision>.*</revision>#<revision>$1</revision>#" pom.xml && rm pom.xml.bak; }
  # the commit that set <revision> to VERSION (the tag points at it)
  release_commit() { git rev-parse -q --verify "refs/tags/${VERSION}^{commit}" || git log --format=%H -1 --grep="^Release ${VERSION}$"; }
  # builds run in a throwaway worktree so the main checkout (and this script) stay on master
  WORK="$(mktemp -d)"
  cleanup() { rm -rf "$WORK"; git worktree prune; }
  trap cleanup EXIT
  checkout() { local dir; dir="$(mktemp -d "${WORK}/src.XXXXXX")"; git worktree add -q --detach "$dir" "$1"; echo "$dir"; }

  [[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "version must be x.y.z: $VERSION" >&2; exit 1; }
  [[ "$NEXT" == *-SNAPSHOT ]] || { echo "next version must end with -SNAPSHOT: $NEXT" >&2; exit 1; }
  [[ -z "$NOTES" || -f "$NOTES" ]] || { echo "notes file not found: $NOTES" >&2; exit 1; }
  [[ "$(git branch --show-current)" == "master" ]] || { echo "run from master" >&2; exit 1; }
  [[ -z "$(git status --porcelain --untracked-files=no)" ]] || { echo "working tree has changes" >&2; exit 1; }
  gh auth status >/dev/null

  git fetch -q origin master --tags
  git merge -q --ff-only origin/master

  step "1/6 version ${VERSION} on master"
  if git rev-parse -q --verify "refs/tags/${VERSION}" >/dev/null; then
    echo "tag ${VERSION} exists, skipping"
  elif [[ "$(revision)" == "$VERSION" ]]; then
    echo "pom.xml is already ${VERSION}"
  else
    set_revision "$VERSION"
    git commit -q -am "Release ${VERSION}"
    git push -q origin master
  fi

  step "2/6 deploy skrapers ${VERSION} to Maven Central"
  if curl -fsI "$CENTRAL_POM" >/dev/null 2>&1; then
    echo "already on Maven Central, skipping"
  else
    (cd "$(checkout "$(release_commit)")" && ./mvnw -B clean deploy -Possrh -DskipTests)
  fi

  step "3/6 tag ${VERSION}"
  if git rev-parse -q --verify "refs/tags/${VERSION}" >/dev/null; then
    echo "tag exists"
  else
    git tag -a "$VERSION" -m "$VERSION" "$(release_commit)"
  fi
  git push -q origin "refs/tags/${VERSION}"

  step "4/6 build the CLI and MCP jars at ${VERSION}"
  BUILD="$(checkout "$VERSION")"
  (cd "$BUILD" && ./mvnw -B -q clean package -DskipTests -pl cli,mcp -am)
  ASSETS_DIR="${WORK}/assets"
  mkdir -p "$ASSETS_DIR"
  cp "${BUILD}/cli/target/cli.jar" "${ASSETS_DIR}/skraper-cli.jar"
  cp "${BUILD}/mcp/target/skraper-mcp.jar" "${ASSETS_DIR}/skraper-mcp.jar"

  step "5/6 GitHub release ${VERSION}"
  if gh release view "$VERSION" -R "$REPO" >/dev/null 2>&1; then
    gh release upload "$VERSION" -R "$REPO" --clobber "${ASSETS_DIR}"/*.jar
  else
    if [[ -n "$NOTES" ]]; then notes_args=(--notes-file "$NOTES"); else notes_args=(--generate-notes); fi
    gh release create "$VERSION" -R "$REPO" --verify-tag --latest --title "$VERSION" "${notes_args[@]}" "${ASSETS_DIR}"/*.jar
  fi

  step "6/6 next development version ${NEXT}"
  if [[ "$(revision)" == "$NEXT" ]]; then
    echo "pom.xml is already ${NEXT}"
  else
    set_revision "$NEXT"
    git commit -q -am "Update snapshot version"
    git push -q origin master
  fi

  printf '\nReleased %s: https://github.com/%s/releases/tag/%s\n' "$VERSION" "$REPO" "$VERSION"
}

main "$@"
