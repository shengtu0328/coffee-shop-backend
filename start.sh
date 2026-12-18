#!/bin/sh
set -eu

if [ -z "${JAVA_HOME:-}" ]; then
    echo "JAVA_HOME is not set. Install JDK 8 and set JAVA_HOME to a JDK, not a JRE." >&2
    exit 1
fi

if [ ! -x "$JAVA_HOME/bin/javac" ]; then
    echo "JAVA_HOME must point to a JDK 8 installation that contains bin/javac." >&2
    exit 1
fi

BASE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
cd "$BASE_DIR"
exec sh ./mvnw spring-boot:run "$@"
