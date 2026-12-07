#!/usr/bin/env bash
# Checks the screen mockups in mockups/*/mockup.json against the code they stand for.
#
#   ./scripts/mockup-status.sh          a line per mockup: current, stale, superseded, draft, missing link
#   ./scripts/mockup-status.sh --json   the same as JSON
#
# A mockup is stale when it's approved but one of its "sources" changed after its "commit".
# Exits with 1 if any approved mockup is stale. See mockups/README.md.
. "$(dirname "$0")/_lib.sh"
json=0
case "${1:-}" in -h|--help) usage; exit 0 ;; --json) json=1 ;; "") ;; *) die "Unknown option $1" ;; esac
have jq || die "Needs jq"
stale=0; out="[]"
for f in mockups/*/mockup.json; do
  [[ -f "$f" ]] || continue
  name="$(jq -r '.name // empty' "$f")"; [[ -n "$name" ]] || name="$(basename "$(dirname "$f")")"
  st="$(jq -r '.status // "draft"' "$f")"; commit="$(jq -r '.commit // empty' "$f")"; link="$(jq -r '.artifact // empty' "$f")"
  changed=()
  if [[ "$st" == approved && -n "$commit" ]]; then
    if git rev-parse -q --verify "$commit^{commit}" >/dev/null; then
      mapfile -t srcs < <(jq -r '.sources[]?' "$f")
      if (( ${#srcs[@]} )); then mapfile -t changed < <(git diff --name-only "$commit" HEAD -- "${srcs[@]}"); fi
    else changed=("(commit $commit not found)"); fi
  fi
  state="$st"
  [[ "$st" == approved ]] && { (( ${#changed[@]} )) && { state=stale; stale=1; } || state=current; }
  [[ -z "$link" ]] && note="missing link" || note=""
  out="$(jq --arg n "$name" --arg s "$state" --arg c "$commit" --arg l "$link" --arg a "$(jq -r '.approved // ""' "$f")" \
    --argjson ch "$(printf '%s\n' "${changed[@]}" | jq -R . | jq -s 'map(select(length > 0))')" \
    '. + [{name: $n, state: $s, approved: $a, commit: $c, artifact: $l, changed: $ch}]' <<<"$out")"
  if (( !json )); then
    printf '%-18s %-11s %s%s\n' "$name" "$state" "$( [[ -n "$commit" ]] && echo "since $commit" )" "$( [[ -n "$note" ]] && echo " · $note" )"
    (( ${#changed[@]} )) && printf '    changed: %s\n' "${changed[@]}"
  fi
done
(( json )) && jq . <<<"$out"
exit "$stale"
