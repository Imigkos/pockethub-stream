#!/usr/bin/env bash
# Static analysis for PocketHub's own Kotlin: core and the app, except the UI files and the vendored stream client.
# Downloads detekt's command-line tool once (checked against its SHA-256) and runs it with config/detekt.
# Usage: scripts/Run-Detekt.sh [more detekt arguments, such as --create-baseline]
set -euo pipefail
version=1.23.8
sha256=3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245
cache="${DETEKT_CACHE:-$HOME/.cache/detekt}"
jar="$cache/detekt-cli-$version-all.jar"
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if [ ! -f "$jar" ] || ! echo "$sha256  $jar" | sha256sum --check --status; then
  mkdir -p "$cache"
  curl --fail --silent --show-error --location --retry 3 --output "$jar.part" \
    "https://repo1.maven.org/maven2/io/gitlab/arturbosch/detekt/detekt-cli/$version/detekt-cli-$version-all.jar"
  if ! echo "$sha256  $jar.part" | sha256sum --check --status; then
    rm -f "$jar.part"
    echo "The detekt download doesn't match its checksum." >&2
    exit 1
  fi
  mv "$jar.part" "$jar"
fi

cd "$root"
mkdir -p build/reports/detekt
java -jar "$jar" --build-upon-default-config --config config/detekt/detekt.yml --baseline config/detekt/baseline.xml \
  --input core/src/main/kotlin,app/src/main/java --excludes '**/ui/**,**/StreamSkin.kt' \
  --report txt:build/reports/detekt/detekt.txt --report md:build/reports/detekt/detekt.md "$@"
