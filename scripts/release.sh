#!/usr/bin/env bash
# Ships a release.
#
#   ./scripts/release.sh --bump patch|minor|major [--beta] [--dry-run]
#   ./scripts/release.sh 0.2.0 [--dry-run]
#
#  1. stops unless the tree is clean and you are on a branch
#  2. git pull --ff-only (never forces; explains and stops if that fails)
#  3. runs ./scripts/lint.sh and ./scripts/test.sh
#  4. bumps the version in VERSION (--beta makes x.y.z-beta.N, a GitHub pre-release)
#  5. writes CHANGELOG.md and the release notes with git-cliff from the Conventional Commits
#  6. commits, tags (signed) and pushes, which starts the release workflow on GitHub (CI builds)
#  7. the workflow signs the APKs, writes SHA256SUMS, SHA256SUMS.asc and latest.json (update metadata)
#  8. creates the GitHub release (a pre-release for beta) with every file in scripts/release-assets.sh
#  9. pushes the cosign-signed image to ghcr.io/lin8x/fluidtv-launcher; release.sh has already
#     pointed server/docker-compose.yml at that version
# 10. waits for every file, then runs ./scripts/status.sh
# --dry-run runs every check and shows what would happen, changing nothing (works with --bump too).
# Signing keys come from GitHub secrets (see ./scripts/doctor.sh); until they exist only --dry-run works.
. "$(dirname "$0")/_lib.sh"
. scripts/release-assets.sh
bump=""; want=""; beta=0; dry=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --bump) bump="${2:?--bump needs patch, minor or major}"; shift 2 ;;
    --beta) beta=1; shift ;;
    --dry-run|--dry) dry=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) want="$1"; shift ;;
  esac
done
[[ -n "$bump$want" ]] || die "Say what to release: --bump patch|minor|major, or a version. See --help."

step "1. Clean tree on a branch"
br="$(git rev-parse --abbrev-ref HEAD)"
[[ "$br" != HEAD ]] || die "Not on a branch (detached HEAD). git switch main first."
[[ -z "$(git status --porcelain)" ]] || die "Uncommitted changes. Commit or stash them first."
ok "$br, clean"

step "2. Up to date with GitHub"
if ! git pull --ff-only --quiet origin "$br" 2>/tmp/fluidtv-pull.err; then
  cat /tmp/fluidtv-pull.err >&2
  die "git pull --ff-only failed: your branch and origin/$br have both changed. Rebase or merge yourself (git pull --rebase), then run this again. Nothing was forced."
fi
ok "up to date"

cur="$(version)"; core="${cur%%-*}"; IFS=. read -r ma mi pa <<<"$core"
if [[ -n "$want" ]]; then new="${want#v}"
else
  case "$bump" in
    patch) [[ "$cur" == *-* ]] && new="$core" || new="$ma.$mi.$((pa + 1))" ;;
    minor) new="$ma.$((mi + 1)).0" ;; major) new="$((ma + 1)).0.0" ;;
    *) die "--bump takes patch, minor or major" ;;
  esac
  if (( beta )); then
    n=1; while git rev-parse --verify --quiet "refs/tags/v$new-beta.$n" >/dev/null; do n=$((n + 1)); done
    [[ "$cur" == "$new-beta."* ]] && n=$(( ${cur##*.} + 1 ))
    new="$new-beta.$n"
  fi
fi
[[ "$new" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-beta\.[0-9]+)?$ ]] || die "Not a release version: $new"
tag="v$new"
git rev-parse --verify --quiet "refs/tags/$tag" >/dev/null && die "Tag $tag already exists."
step "Releasing $tag (now $cur)$([[ "$new" == *-beta* ]] && echo ', beta')"

problems=()
have git-cliff || problems+=("git-cliff is needed for the changelog (cargo install git-cliff)")
have gh && gh auth status >/dev/null 2>&1 || problems+=("gh must be signed in to watch the release")
[[ -n "$(git config user.signingkey)" ]] || problems+=("no git signing key (git config user.signingkey) for the signed tag")
secrets="$(gh secret list --repo "$REPO" --json name --jq '.[].name' 2>/dev/null || true)"
for s in ANDROID_KEYSTORE_B64 ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_ALIAS RELEASE_GPG_PRIVATE_KEY RELEASE_GPG_PASSPHRASE; do
  grep -qx "$s" <<<"$secrets" || problems+=("GitHub secret $s is missing (run ./scripts/keys.sh once)")
done
[[ -s docs/release-key.asc ]] || problems+=("no published release key (docs/release-key.asc)")
if (( ${#problems[@]} )); then
  for p in "${problems[@]}"; do warn "$p"; done
  (( dry )) || die "Fix the above first (./scripts/doctor.sh shows them too)."
fi

step "3. Lint and tests"
./scripts/lint.sh
./scripts/test.sh all

step "4-5. Version and changelog"
notes="$(git cliff --unreleased --tag "$tag" --strip header 2>/dev/null || echo "(git-cliff unavailable)")"
echo "$notes" | sed 's/^/    /' | head -40
step "Files the release must have"
{ expected_assets; expected_signatures; } | sed 's/^/    /'
if (( dry )); then ok "Dry run finished: would release $tag. Nothing changed."; exit 0; fi

./scripts/version.sh "$new"
sed -i -E "s#^(\s*image: ).*#\1$IMAGE:$new#" server/docker-compose.yml
run git cliff --tag "$tag" -o CHANGELOG.md
git add VERSION CHANGELOG.md server/docker-compose.yml
run git commit -S -m "chore(release): $tag"
run git tag -s "$tag" -m "FluidTV $new"
step "6. Push (starts the release workflow)"
run git push origin "$br" "$tag"

step "7-9. Waiting for the release workflow to sign and publish every file"
missing=1
for _ in $(seq 1 120); do
  names="$(gh release view "$tag" --repo "$REPO" --json assets --jq '.assets[].name' 2>/dev/null || true)"
  missing=0
  while read -r a; do grep -qxF "$a" <<<"$names" || missing=$((missing + 1)); done < <(expected_assets; expected_signatures)
  (( missing == 0 )) && { ok "$tag is published with every file"; break; }
  sleep 30
done
(( missing == 0 )) || warn "$missing file(s) still missing after an hour; look at the release workflow."
step "10. Status"
./scripts/status.sh --no-fetch
