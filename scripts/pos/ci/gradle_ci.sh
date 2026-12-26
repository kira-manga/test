#!/usr/bin/env bash
set -euo pipefail

# Standardized POS CI Gradle runner with parallel execution, build cache,
# tuned JVM heap/metaspace, bounded Maven Central 429 mirror retry, and
# wall-clock timing reporting.

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <gradle-task-or-flag> [...]" >&2
  exit 2
fi

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
pos_dir="$repo_root/apps/pos"

workers="${POS_GRADLE_WORKERS:-4}"
jvmargs="${POS_GRADLE_JVMARGS:--Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8}"
daemon="${POS_GRADLE_DAEMON:-false}"
incremental="${POS_KOTLIN_INCREMENTAL:-true}"
test_forks="${POS_TEST_MAX_PARALLEL_FORKS:-1}"
test_max_heap="${POS_TEST_MAX_HEAP:-}"
test_sysprops="${POS_TEST_SYSPROPS:-}"
test_show_streams="${POS_TEST_SHOW_STREAMS:-false}"
test_timeout_seconds="${POS_TEST_TIMEOUT_SECONDS:-}"
include_android="${POS_INCLUDE_ANDROID:-true}"
gradle_info="${POS_GRADLE_INFO:-false}"
extra_init="${POS_GRADLE_EXTRA_INIT:-}"

cd "$pos_dir"

declare -a cmd=(
  ./gradlew
  --console=plain
  --build-cache
  --parallel
  "--max-workers=$workers"
  "-Dorg.gradle.daemon=$daemon"
  "-Dorg.gradle.vfs.watch=false"
  "-Dorg.gradle.jvmargs=$jvmargs"
  "-Pkotlin.incremental=$incremental"
)

if [[ "$include_android" == "false" ]]; then
  cmd+=(-Ppos.includeAndroid=false)
fi

if [[ "$gradle_info" == "true" ]]; then
  cmd+=(--info)
fi

if [[ -n "$extra_init" ]]; then
  cmd+=(-I "$extra_init")
fi

log_file="$(mktemp)"
mirror_init=""
forks_init=""
cleanup() {
  rm -f "$log_file"
  if [[ -n "$mirror_init" ]]; then rm -f "$mirror_init"; fi
  if [[ -n "$forks_init" ]]; then rm -f "$forks_init"; fi
}
trap cleanup EXIT

if { [[ "$test_forks" =~ ^[0-9]+$ ]] && (( test_forks > 1 )); } || [[ -n "$test_max_heap" ]] || [[ -n "$test_sysprops" ]] || [[ "$test_show_streams" == "true" ]] || [[ "${POS_LOG_SUITES:-true}" == "true" ]]; then
  forks_init="$(mktemp --suffix=.init.gradle)"
  {
    echo "gradle.projectsEvaluated {"
    echo "    allprojects {"
    echo "        tasks.withType(org.gradle.api.tasks.testing.Test).configureEach {"
    if [[ "$test_forks" =~ ^[0-9]+$ ]] && (( test_forks > 1 )); then
      echo "            maxParallelForks = ${test_forks}"
    fi
    if [[ -n "$test_max_heap" ]]; then
      echo "            maxHeapSize = '${test_max_heap}'"
    fi
    if [[ -n "$test_timeout_seconds" ]]; then
      echo "            systemProperty 'junit.jupiter.execution.timeout.default', '${test_timeout_seconds}s'"
    fi
    if [[ -n "$test_sysprops" ]]; then
      for kv in $test_sysprops; do
        k="${kv%%=*}"
        v="${kv#*=}"
        k="${k#-D}"
        echo "            systemProperty '${k}', '${v}'"
      done
    fi
    echo "            testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL; showExceptions = true; showCauses = true }"
    if [[ "$test_show_streams" == "true" ]]; then
      echo "            testLogging { showStandardStreams = true }"
    fi
    if [[ "${POS_LOG_SUITES:-true}" == "true" ]]; then
      cat <<'EOFLOG'
            beforeSuite { desc ->
                if (desc.className != null) {
                    println("POS_CI_SUITE_START ${desc.className}")
                }
            }
            afterSuite { desc, result ->
                if (desc.className != null) {
                    def secs = ((result.endTime - result.startTime) / 1000.0)
                    println(String.format("POS_CI_SUITE_END %.1fs %s %s (%d tests)", secs, result.resultType, desc.className, result.testCount))
                }
            }
EOFLOG
    fi
    if [[ "${POS_LOG_TESTS:-false}" == "true" ]]; then
      cat <<'EOFTLOG'
            beforeTest { desc ->
                println("POS_CI_TEST_START ${desc.className}#${desc.name}")
            }
            afterTest { desc, result ->
                def secs = ((result.endTime - result.startTime) / 1000.0)
                println(String.format("POS_CI_TEST_END %.1fs %s %s#%s", secs, result.resultType, desc.className, desc.name))
            }
EOFTLOG
    fi
    echo "        }"
    echo "    }"
    echo "}"
  } > "$forks_init"
  cmd+=(-I "$forks_init")
fi

start_ts="$(date +%s)"
set +e
"${cmd[@]}" "$@" 2>&1 | tee "$log_file"
status=${PIPESTATUS[0]}
set -e

if [[ "$status" -ne 0 ]] && grep -Eq "status code 429 from server|Too Many Requests|was not found in any of the following sources|Could not resolve all artifacts|Could not resolve all files for configuration|Read timed out|Connection reset" "$log_file"; then
  echo "POS_CI_MAVEN_RETRY=1 (retrying once via Google Maven Central mirror after transient resolution failure)" >&2
  mirror_init="$(mktemp --suffix=.init.gradle)"
  cat > "$mirror_init" <<'EOFMIRROR'
gradle.settingsEvaluated { settings ->
    def central = ['https://repo.maven.apache.org/maven2', 'https://repo.maven.apache.org/maven2/']
    [settings.pluginManagement.repositories, settings.dependencyResolutionManagement.repositories].each { repositories ->
        repositories.withType(org.gradle.api.artifacts.repositories.MavenArtifactRepository).each { repository ->
            if (repository.url.toString() in central) {
                repository.url = java.net.URI.create('https://maven-central.storage-download.googleapis.com/maven2/')
            }
        }
    }
}
EOFMIRROR
  set +e
  "${cmd[@]}" -I "$mirror_init" "$@"
  status=$?
  set -e
fi

elapsed=$(( $(date +%s) - start_ts ))

echo "POS_CI_GRADLE_ELAPSED_SECONDS=$elapsed"
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
  {
    echo "- **Gradle elapsed**: ${elapsed}s (workers=${workers}, incremental=${incremental}, build-cache=on)"
    echo "- **Tasks**: \`$*\`"
  } >> "$GITHUB_STEP_SUMMARY"
fi

exit "$status"
