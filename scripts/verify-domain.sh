#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
rm -rf .build/domain
mkdir -p .build/domain reports
mapfile -t sources < <(find core/src/main/java -name '*.java' -print | sort)
javac --release 21 -encoding UTF-8 -d .build/domain "${sources[@]}" core/src/test/java/io/orderflow/domain/DomainVerification.java
java -cp .build/domain io.orderflow.domain.DomainVerification "${1:-reports/domain-tests.xml}"
