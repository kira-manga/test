#!/usr/bin/env bash
set -euo pipefail

# Standardized POS CI Gradle runner with parallel execution, build cache,
# tuned JVM heap/metaspace, and wall-clock timing reporting.

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <gradle-task-or-flag> [...]" >&2
  exit 2
fi

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
pos_dir="$repo_root/apps/pos"

workers="${POS_GRADLE_WORKERS:-4}"
jvmargs="${POS_GRADLE_JVMARGS:--Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8}"
daemon="${POS_GRADLE_DAEMON:-false}"
incremental="${POS_KOTLIN_INCREMENTAL:-false}"

cd "$pos_dir"

declare -a cmd=(
  ./gradlew
  --console=plain
  --build-cache
  --parallel
  "--max-workers=$workers"
  "-Dorg.gradle.daemon=$daemon"
  "-Dorg.gradle.jvmargs=$jvmargs"
  "-Pkotlin.incremental=$incremental"
)

start_ts="$(date +%s)"
"${cmd[@]}" "$@"
status=$?
elapsed=$(( $(date +%s) - start_ts ))

echo "POS_CI_GRADLE_ELAPSED_SECONDS=$elapsed"
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
  {
    echo "- **Gradle elapsed**: ${elapsed}s (workers=${workers}, incremental=${incremental}, build-cache=on)"
    echo "- **Tasks**: \`$*\`"
  } >> "$GITHUB_STEP_SUMMARY"
fi

exit "$status"
