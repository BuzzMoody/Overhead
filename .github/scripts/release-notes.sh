#!/usr/bin/env bash
# Prints release notes, after an optional opening paragraph in $SUMMARY. $VERSION is the new version, like v0.1.0.
# They come from a draft release if there is one, or else from the "Release notes" section of every pull request
# merged since the last release. Those are grouped by label: "enhancement" under What's new, "bug" under Fixes, and
# anything else under Improvements.
set -euo pipefail

if [ -n "${SUMMARY:-}" ]; then
    printf '%s\n\n' "$SUMMARY"
fi

# Whatever its tag, as GitHub can drop a draft's tag when it's edited.
draft=$(gh api "repos/$GITHUB_REPOSITORY/releases" --jq '.[] | select(.draft) | .body' | tr -d '\r')
if [ -n "$draft" ]; then
    # Its first line is the last commit it covers, so that nothing merged since is left out.
    covered=$(sed -nE '1s/^<!-- Covers everything up to ([0-9a-f]{40}) -->$/\1/p' <<< "$draft")
    if [ "$covered" != "$(git rev-parse HEAD)" ]; then
        echo "::error::The draft release notes don't cover everything on main. Update or delete them, then try again." >&2
        exit 1
    fi
    sed "1d; s/vNEXT/$VERSION/g" <<< "$draft"
    exit
fi

previous=$(git describe --tags --abbrev=0 2>/dev/null || true)
range=${previous:+$previous..}HEAD

new='' improvements='' fixes=''
updated_dependencies=false
# Squash merges end their commit title with the pull request number.
for number in $(git log --reverse --format=%s "$range" | sed -nE 's/.*\(#([0-9]+)\)$/\1/p'); do
    pull=$(gh pr view "$number" --json title,body,author,labels)
    if [ "$(jq -r .author.is_bot <<< "$pull")" = true ]; then
        updated_dependencies=true
        continue
    fi

    # Stops at the next heading or line across the page.
    notes=$(jq -r .body <<< "$pull" | tr -d '\r' | perl -0pe 's/<!--.*?-->//gs' |
        awk '/^(## |---+$)/{ inside = ($0 == "## Release notes"); next } inside' | sed '/^[[:space:]]*$/d')
    notes=${notes:-$(jq -r .title <<< "$pull")}
    # A single sentence becomes a list item, like the rest.
    if [[ "$notes" != "- "* ]]; then notes="- $notes"; fi

    case " $(jq -r '[.labels[].name] | join(" ")' <<< "$pull") " in
        *" enhancement "*) new+="$notes"$'\n' ;;
        *" bug "*) fixes+="$notes"$'\n' ;;
        *) improvements+="$notes"$'\n' ;;
    esac
done
if [ "$updated_dependencies" = true ]; then
    improvements+=$'- The libraries and build tools Overhead relies on were updated to their latest versions.\n'
fi

if [ -n "$new" ]; then printf "## What's new\n\n%s\n" "$new"; fi
if [ -n "$improvements" ]; then printf '## Improvements\n\n%s\n' "$improvements"; fi
if [ -n "$fixes" ]; then printf '## Fixes\n\n%s\n' "$fixes"; fi
if [ -n "$previous" ]; then
    printf '**Full list of changes:** [%s to %s](https://github.com/%s/compare/%s...%s)\n' "$previous" "$VERSION" \
        "$GITHUB_REPOSITORY" "$previous" "$VERSION"
fi
