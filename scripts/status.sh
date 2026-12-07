#!/usr/bin/env bash
# Where FluidTV stands. Read-only: it never changes anything.
#
#   ./scripts/status.sh              fetch from GitHub first
#   ./scripts/status.sh --no-fetch   use what git already knows
#   ./scripts/status.sh --json       the same, as JSON
#   ./scripts/status.sh --offline    skip GitHub's API entirely (local git only)
#
# Shows: this checkout (branch, VERSION, latest tag, commit, uncommitted files, ahead/behind
# origin/main); main on GitHub (its version and latest commit); the latest release (version, date,
# stable or beta, whether every expected file is attached, and separately its checksums and
# signatures) and a newer pre-release if there is one; what is waiting to be released (commits since
# the last tag by type, the next version from git-cliff, drafts, open release PRs, running or failed
# release workflows). Ends with one summary line. GitHub details come from gh when signed in,
# otherwise from the public API (no drafts then); if GitHub can't be reached it says so.
. "$(dirname "$0")/_lib.sh"
. scripts/release-assets.sh
fetch=1; json=0; offline=0
for a in "$@"; do
  case "$a" in
    --no-fetch) fetch=0 ;; --json) json=1 ;; --offline) offline=1; fetch=0 ;;
    -h|--help) usage; exit 0 ;; *) die "Unknown option: $a" ;;
  esac
done
have jq || die "status.sh needs jq."
say() { (( json )) || echo "$@"; }

fetched=true
if (( fetch )); then git fetch --quiet --tags origin 2>/dev/null || fetched=false; fi
branch="$(git rev-parse --abbrev-ref HEAD)"; ver="$(version)"
tag="$(git describe --tags --abbrev=0 --match 'v[0-9]*' 2>/dev/null || echo "")"
commit="$(git log -1 --format='%h %s')"; dirty="$(git status --porcelain | wc -l | tr -d ' ')"
ahead=0; behind=0; main_ver=""; main_commit=""
if git rev-parse --verify --quiet origin/main >/dev/null; then
  read -r ahead behind < <(git rev-list --left-right --count HEAD...origin/main)
  main_ver="$(git show origin/main:VERSION 2>/dev/null | tr -d ' \n' || true)"
  main_commit="$(git log -1 --format='%h %s (%cr)' origin/main)"
fi
since="${tag:+$tag..}origin/main"; git rev-parse --verify --quiet origin/main >/dev/null || since="${tag:+$tag..}HEAD"
mapfile -t pending < <(git log --format='%s' "$since" 2>/dev/null)
declare -A groups=()
for s in "${pending[@]}"; do
  t="$(sed -nE 's/^([a-z]+)(\([^)]*\))?!?:.*/\1/p' <<<"$s")"; [[ -n "$t" ]] || t=other
  groups[$t]=$(( ${groups[$t]:-0} + 1 ))
done
groups_json="$(for k in "${!groups[@]}"; do printf '%s\t%s\n' "$k" "${groups[$k]}"; done | jq -Rn '[inputs | split("\t") | {(.[0]): (.[1]|tonumber)}] | add // {}')"
next=""; have git-cliff && next="$(git cliff --bumped-version 2>/dev/null | tail -1 || true)"

# ---- GitHub
api_src="none"; reach=true
api() {
  if have gh && gh auth status >/dev/null 2>&1; then api_src=gh; gh api "repos/$REPO/$1" 2>/dev/null
  elif have curl; then api_src=public; curl -fsSL -m 15 -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/$REPO/$1" 2>/dev/null
  else return 1; fi
}
rels='[]'; prs='[]'; runs='{"workflow_runs":[]}'
if (( ! offline )); then
  rels="$(api 'releases?per_page=30')" || { reach=false; rels='[]'; }
  if $reach; then
    prs="$(api 'pulls?state=open&per_page=50')" || prs='[]'
    runs="$(api 'actions/workflows/release.yml/runs?per_page=10')" || runs='{"workflow_runs":[]}'
  fi
fi
latest="$(jq -c '[.[] | select(.draft == false)] | first // {}' <<<"$rels")"
stable="$(jq -c '[.[] | select(.draft == false and .prerelease == false)] | first // {}' <<<"$rels")"
newer_pre="$(jq -c --argjson s "$stable" '[.[] | select(.draft == false and .prerelease == true and (.published_at > ($s.published_at // "")))] | first // {}' <<<"$rels")"
drafts="$(jq '[.[] | select(.draft)] | length' <<<"$rels")"
rel_tag="$(jq -r '.tag_name // ""' <<<"$latest")"
mapfile -t attached < <(jq -r '.assets[]?.name' <<<"$latest")
miss_files=(); miss_sigs=()
if [[ -n "$rel_tag" ]]; then
  while read -r a; do [[ " ${attached[*]} " == *" $a "* ]] || miss_files+=("$a"); done < <(expected_assets)
  while read -r a; do [[ " ${attached[*]} " == *" $a "* ]] || miss_sigs+=("$a"); done < <(expected_signatures)
fi
release_prs="$(jq '[.[] | select((.title | test("^chore\\(release\\)|release"; "i")) or ([.labels[]?.name] | index("release")))] | length' <<<"$prs")"
wf_running="$(jq '[.workflow_runs[] | select(.status != "completed")] | length' <<<"$runs")"
wf_failed="$(jq '[.workflow_runs[:5][] | select(.conclusion == "failure")] | length' <<<"$runs")"

# ---- summary
if [[ -z "$rel_tag" ]]; then rs="no release yet"; else rs="release $rel_tag $([[ ${#miss_files[@]} -eq 0 && ${#miss_sigs[@]} -eq 0 ]] && echo complete || echo incomplete)"; fi
summary="$branch @ $ver ($dirty uncommitted, $ahead ahead/$behind behind main) · $rs · ${#pending[@]} commit(s) waiting${next:+, next $next}"
$reach || summary="$summary · GitHub unreachable"

if (( json )); then
  jq -n --arg branch "$branch" --arg ver "$ver" --arg tag "$tag" --arg commit "$commit" --argjson dirty "$dirty" \
    --argjson ahead "$ahead" --argjson behind "$behind" --arg mv "$main_ver" --arg mc "$main_commit" --argjson fetched "$fetched" \
    --argjson reach "$reach" --arg src "$api_src" --argjson latest "$latest" --argjson pre "$newer_pre" \
    --argjson mf "$(printf '%s\n' "${miss_files[@]}" | jq -R . | jq -s 'map(select(length>0))')" \
    --argjson ms "$(printf '%s\n' "${miss_sigs[@]}" | jq -R . | jq -s 'map(select(length>0))')" \
    --argjson waiting "${#pending[@]}" --argjson groups "$groups_json" --arg next "$next" --argjson drafts "$drafts" \
    --argjson rprs "$release_prs" --argjson running "$wf_running" --argjson failed "$wf_failed" --arg summary "$summary" '{
      local: {branch: $branch, version: $ver, latest_tag: $tag, commit: $commit, uncommitted: $dirty, ahead: $ahead, behind: $behind, fetched: $fetched},
      main: {version: $mv, commit: $mc},
      github: {reachable: $reach, source: $src},
      release: {version: ($latest.tag_name // null), date: ($latest.published_at // null), channel: (if $latest.prerelease then "beta" elif $latest.tag_name then "stable" else null end),
                missing_files: $mf, missing_signatures: $ms, newer_prerelease: ($pre.tag_name // null)},
      waiting: {commits: $waiting, by_type: $groups, next_version: $next, drafts: $drafts, release_prs: $rprs, release_runs_running: $running, release_runs_failed: $failed},
      summary: $summary}'
  exit 0
fi

step "This checkout"
say "  branch     $branch"
say "  version    $ver (VERSION)"
say "  last tag   ${tag:-none}"
say "  commit     $commit"
say "  changes    $dirty uncommitted file(s)"
say "  vs main    $ahead ahead, $behind behind$($fetched || echo '  (could not fetch; showing what git last saw)')"
step "main on GitHub"
say "  version    ${main_ver:-unknown}"
say "  commit     ${main_commit:-unknown}"
step "Latest release"
if ! $reach; then warn "GitHub can't be reached right now, so release details are unknown."
elif (( offline )); then say "  (skipped: --offline)"
elif [[ -z "$rel_tag" ]]; then say "  none yet"
else
  say "  $rel_tag  $(jq -r '.published_at' <<<"$latest")  $(jq -r 'if .prerelease then "beta" else "stable" end' <<<"$latest")"
  (( ${#miss_files[@]} )) && warn "missing ${#miss_files[@]} file(s): ${miss_files[*]}" || ok "all $(expected_assets | wc -l | tr -d ' ') release files attached"
  (( ${#miss_sigs[@]} )) && warn "missing checksums/signatures: ${miss_sigs[*]}" || ok "SHA256SUMS, its signature and the public key attached"
  [[ "$(jq -r '.tag_name // ""' <<<"$newer_pre")" != "" ]] && say "  newer pre-release: $(jq -r .tag_name <<<"$newer_pre")"
fi
[[ "$api_src" == public ]] && say "  ${D}(public API: drafts are only visible with gh signed in)${N}"
step "Mockups"
while IFS= read -r l; do say "  $l"; done < <(./scripts/mockup-status.sh 2>/dev/null || true)
step "Waiting to be released"
say "  ${#pending[@]} commit(s) since ${tag:-the start}: $(for k in "${!groups[@]}"; do printf '%s %s  ' "${groups[$k]}" "$k"; done)"
say "  next version ${next:-unknown (install git-cliff)}"
if $reach && (( ! offline )); then say "  $drafts draft(s), $release_prs open release PR(s), release workflow: $wf_running running, $wf_failed failed of the last 5"; fi
echo
echo "${B}$summary${N}"
