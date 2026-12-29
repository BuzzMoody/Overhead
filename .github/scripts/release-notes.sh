#!/usr/bin/env bash
# Prints release notes, after an optional opening paragraph in $SUMMARY. They come from the "Release notes"
# section of every pull request merged since the last release. $VERSION is the new version, like v0.1.0.
set -euo pipefail

if [ -n "${SUMMARY:-}" ]; then
    printf '%s\n\n' "$SUMMARY"
fi

previous=$(git describe --tags --abbrev=0 2>/dev/null || true)
range=${previous:+$previous..}HEAD

updated_dependencies=false
# Squash merges end their commit title with the pull request number.
for number in $(git log --reverse --format=%s "$range" | sed -nE 's/.*\(#([0-9]+)\)$/\1/p'); do
    pull=$(gh pr view "$number" --json title,body,author)
    if [ "$(jq -r .author.is_bot <<< "$pull")" = true ]; then
        updated_dependencies=true
        continue
    fi

    notes=$(jq -r .body <<< "$pull" | tr -d '\r' | perl -0pe 's/<!--.*?-->//gs' |
        awk '/^## /{ inside = ($0 == "## Release notes"); next } inside' | sed '/^[[:space:]]*$/d')
    printf '%s (#%s)\n\n' "${notes:-$(jq -r .title <<< "$pull")}" "$number"
done

if [ "$updated_dependencies" = true ]; then
    printf 'The libraries and build tools Overhead relies on were updated to their latest versions.\n\n'
fi
if [ -n "$previous" ]; then
    printf '**Full list of changes:** [%s to %s](https://github.com/%s/compare/%s...%s)\n' "$previous" "$VERSION" \
        "$GITHUB_REPOSITORY" "$previous" "$VERSION"
fi
