#!/bin/sh
# Minimal POSIX helper: nutzt lokal installiertes gradle oder weist auf Android Studio / GitHub Actions hin.
if command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
else
    echo "Kein lokales Gradle gefunden. Oeffne das Projekt in Android Studio (erstellt gradle-wrapper.jar automatisch) oder nutze den enthaltenen GitHub-Actions-Workflow."
    exit 1
fi
