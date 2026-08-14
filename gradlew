#!/usr/bin/env sh

# Minimal Gradle wrapper launcher.
# This project ships a small gradle-wrapper.jar (gradle/wrapper/gradle-wrapper.jar)
# and a gradle/wrapper/gradle-wrapper.properties that declares the Gradle distribution.

set -eu

APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)

# Prefer JAVA_HOME if set; otherwise fall back to java on PATH.
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA_CMD="$JAVA_HOME/bin/java"
else
  JAVA_CMD="java"
fi

exec "$JAVA_CMD" -jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" "$@"
