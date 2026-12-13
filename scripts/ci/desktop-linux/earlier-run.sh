#!/bin/bash

# Finds the newest run that uploaded an unexpired artifact with this name and writes its id to GITHUB_OUTPUT.
# Reuses artifacts from this branch or from a push to the trusted default branch. Needs actions: read.
# Usage: scripts/ci/desktop-linux/earlier-run.sh <artifact name>

set -euo pipefail

name=$1
branch=${GITHUB_HEAD_REF:-$GITHUB_REF_NAME}
head_repository=$(jq ".pull_request.head.repo.id // $GITHUB_REPOSITORY_ID" "$GITHUB_EVENT_PATH")
default_branch=$(jq -r ".repository.default_branch // empty" "$GITHUB_EVENT_PATH")
artifacts=$(gh api "repos/$GITHUB_REPOSITORY/actions/artifacts?name=$name&per_page=100")
trusted_default_runs=$(gh api "repos/$GITHUB_REPOSITORY/actions/runs" \
  -f branch="$default_branch" -f event=push -F per_page=100 \
  | jq --argjson repository_id "$GITHUB_REPOSITORY_ID" '
    [.workflow_runs[]
      | select(.event == "push" and .head_repository.id == $repository_id)
      | .id]')
run_id=$(jq -r --arg branch "$branch" --argjson head_repository "$head_repository" \
  --arg default_branch "$default_branch" --argjson repository_id "$GITHUB_REPOSITORY_ID" \
  --argjson trusted_default_runs "$trusted_default_runs" '
  [.artifacts[]
    | select((.expired | not) and (
        (.workflow_run.head_branch == $branch and .workflow_run.head_repository_id == $head_repository)
        or (
          .workflow_run.head_branch == $default_branch
          and .workflow_run.head_repository_id == $repository_id
          and (.workflow_run.id as $id | $trusted_default_runs | index($id) != null)
        )
      ))]
  | sort_by(.created_at) | last | .workflow_run.id // empty' <<<"$artifacts")
if [ -n "$run_id" ]; then
  echo "$name: from run $run_id"
  echo "run-id=$run_id" >> "$GITHUB_OUTPUT"
else
  echo "$name: not built yet"
fi
