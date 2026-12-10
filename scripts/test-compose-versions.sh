#!/usr/bin/env bash
# Runs the iOS Compose view hierarchy tests (:library-compose ComposeViewHierarchyIosTest) linked
# against several Compose Multiplatform versions. The module is compiled against one version
# (compose-multiplatform-libraries in gradle/libs.versions.toml); an app links it with its own, and
# the view hierarchy reaches compose-ui internals. For each version this reports:
#   - linkage: what klib partial linkage could not link in the library (-Xpartial-linkage-loglevel)
#   - mode:    layout_nodes (the full tree) or markers (the fallback), as the vh request answered
#   - tests:   failed / total. A failed LayoutNode test with mode=markers means the internals
#              changed and apps on that version get the fallback; a failed "never throws" test
#              would be a crash.
#
# Usage: scripts/test-compose-versions.sh [--latest] [--list] [version ...]
#   version ...  test these versions only
#   (none)       the catalog's versions (the libraries' and the sample's), and from Maven Central
#                the latest patch of every minor release from the libraries' one on, so a new
#                Compose Multiplatform release is picked up without editing this script
#   --latest     also the newest published version, pre-releases included
#   --list       print the versions and exit
# On GitHub Actions the summary also goes to the job summary. Exits non-zero if any version fails.
set -euo pipefail

cd "$(dirname "$0")/.."

latest=false
list=false
versions=()
for arg in "$@"; do
  case "$arg" in
    --latest) latest=true ;;
    --list) list=true ;;
    -*) echo "unknown option: $arg" >&2; exit 2 ;;
    *) versions+=("$arg") ;;
  esac
done

catalog_version() {
  sed -nE "s/^$1 = \"([^\"]+)\"/\1/p" gradle/libs.versions.toml
}

libraries=$(catalog_version compose-multiplatform-libraries)
metadata=""
if [ ${#versions[@]} -eq 0 ] || $latest; then
  metadata=$(curl -fsS https://repo1.maven.org/maven2/org/jetbrains/compose/ui/ui/maven-metadata.xml || true)
  if [ -z "$metadata" ]; then
    echo "warning: Maven Central is not reachable; testing the catalog's versions only" >&2
  fi
fi

if [ ${#versions[@]} -eq 0 ]; then
  versions=("$libraries" "$(catalog_version compose-multiplatform)")
  if [ -n "$metadata" ]; then
    stable=$(sed -nE 's|.*<version>([0-9]+\.[0-9]+\.[0-9]+)</version>.*|\1|p' <<<"$metadata" | sort -V)
    first_minor=${libraries%.*}
    for minor in $(cut -d. -f1,2 <<<"$stable" | sort -V -u); do
      # Minors older than the libraries' cannot be linked: Gradle resolves the app up to it.
      if [ "$(printf '%s\n' "$first_minor" "$minor" | sort -V | head -1)" = "$first_minor" ]; then
        versions+=("$(grep -E "^${minor//./\\.}\.[0-9]+$" <<<"$stable" | tail -1)")
      fi
    done
  fi
fi

if $latest && [ -n "$metadata" ]; then
  versions+=("$(sed -nE 's|.*<latest>([^<]+)</latest>.*|\1|p' <<<"$metadata")")
fi

# Unique, oldest first.
IFS=$'\n' read -r -d '' -a versions < <(printf '%s\n' "${versions[@]}" | grep -v '^$' | sort -V -u && printf '\0')

if $list; then
  printf '%s\n' "${versions[@]}"
  exit 0
fi

test_class="com.bugsee.kmp.compose.ComposeViewHierarchyIosTest"
results_dir="library-compose/build/test-results/iosSimulatorArm64Test"
logs_dir="build/compose-versions"
mkdir -p "$logs_dir"

summary=()
rows=()
status=0
for version in "${versions[@]}"; do
  log="$logs_dir/$version.log"
  echo "== Compose Multiplatform $version (log: $log)"
  rm -rf "$results_dir"
  if ./gradlew :library-compose:iosSimulatorArm64Test --tests "$test_class" \
      -Pbugsee.test.composeVersion="$version" >"$log" 2>&1; then
    build="ok"
  else
    build="failed"
    status=1
  fi

  # Unlinked symbols used by the library itself (not by the test code).
  linkage=$(grep -c "^w: <com.bugsee:library-compose> " "$log" || true)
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
  rows+=("| $version | $build | $linkage | ${mode:--} | $failed/$tests |")
  echo "   $line"
  if [ "$linkage" != "0" ]; then
    grep "^w: <com.bugsee:library-compose> " "$log" | sed 's/^/   /' | head -10
  fi
done

echo
echo "Summary"
printf '  %s\n' "${summary[@]}"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### Compose view hierarchy against Compose Multiplatform versions"
    echo
    echo "The library is compiled against $(catalog_version compose-multiplatform-libraries)."
    echo
    echo "| Compose Multiplatform | Build | Linkage warnings | Mode | Failed tests |"
    echo "|---|---|---|---|---|"
    printf '%s\n' "${rows[@]}"
  } >>"$GITHUB_STEP_SUMMARY"
fi

exit $status
