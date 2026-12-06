#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
javac -encoding UTF-8 -d "$scratch" $(find app/src/main/java/dev/opaltype/engine -name '*.java') tests/TypingTest.java
java -ea -cp "$scratch" dev.opaltype.TypingTest
