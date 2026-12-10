#!/usr/bin/env bash
# Runs the iOS Compose view hierarchy tests (ComposeViewHierarchyIosTest) linked against several
# Compose Multiplatform versions. The library is compiled against one version (see
# compose-multiplatform-protect in gradle/libs.versions.toml); an app links it with its own, and
# the view hierarchy reaches compose-ui internals. For each version this reports:
#   - linkage: what klib partial linkage could not link in the library (-Xpartial-linkage-loglevel)
#   - mode:    layout_nodes (the full tree) or markers (the fallback), as the vh request answered
#   - tests:   passed / total; a failed LayoutNode test with mode=markers means the internals
#              changed and the fallback took over; a failed "never throws" test is a crash.
#
# Usage: scripts/test-compose-versions.sh [version ...]
set -euo pipefail

cd "$(dirname "$0")/.."

versions=("$@")
if [ ${#versions[@]} -eq 0 ]; then
  versions=(1.9.3 1.10.3 1.11.1 1.12.2 1.13.0)
fi

test_class="com.bugsee.kmp.ComposeViewHierarchyIosTest"
results_dir="library/build/test-results/iosSimulatorArm64Test"
logs_dir="build/compose-versions"
mkdir -p "$logs_dir"

summary=()
status=0
for version in "${versions[@]}"; do
  log="$logs_dir/$version.log"
  echo "== Compose Multiplatform $version (log: $log)"
  rm -rf "$results_dir"
  if ./gradlew :library:iosSimulatorArm64Test --tests "$test_class" \
      -Pbugsee.test.composeVersion="$version" >"$log" 2>&1; then
    build="ok"
  else
    build="failed"
    status=1
  fi

  # Unlinked symbols used by the library itself (not by the test code).
  linkage=$(grep -c "^w: <com.bugsee:library> " "$log" || true)
  xml=$(ls "$results_dir"/*.xml 2>/dev/null | head -1 || true)
  if [ -n "$xml" ]; then
    tests=$(grep -oE 'tests="[0-9]+"' "$xml" | head -1 | grep -oE '[0-9]+')
    failed=$(( $(grep -oE 'failures="[0-9]+"' "$xml" | head -1 | grep -oE '[0-9]+') + \
               $(grep -oE 'errors="[0-9]+"' "$xml" | head -1 | grep -oE '[0-9]+') ))
    mode=$(grep -oE 'BUGSEE_COMPOSE_VH mode=[a-z_]+' "$xml" | head -1 | sed 's/.*mode=//' || true)
  else
    tests="-"; failed="-"; mode="-"
  fi
  line="$version: build=$build linkage_warnings=$linkage mode=${mode:--} tests_failed=$failed/$tests"
  summary+=("$line")
  echo "   $line"
  if [ "$linkage" != "0" ]; then
    grep "^w: <com.bugsee:library> " "$log" | sed 's/^/   /' | head -10
  fi
done

echo
echo "Summary"
printf '  %s\n' "${summary[@]}"
exit $status
