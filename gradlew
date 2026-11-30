#!/bin/sh
# FastLens gradlew: uses the local Gradle 8.2 distribution, falls back to PATH.
if [ -x "$HOME/gradle-8.2/bin/gradle" ]; then
  exec "$HOME/gradle-8.2/bin/gradle" "$@"
else
  exec gradle "$@"
fi
