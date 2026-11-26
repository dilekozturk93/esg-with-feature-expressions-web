#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

mvn -q -DskipTests -f lib/esg-core/pom.xml install
# clean: when only the engine changed, package would find the web classes up to
# date, keep the jar it built before and so ship the old engine inside it.
mvn -q -DskipTests clean package
