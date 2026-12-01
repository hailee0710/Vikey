#!/usr/bin/env bash
# Build the app inside Docker — no JDK/SDK on the host beyond the Android SDK,
# which is reused read-only.
#
#   tools/build-docker.sh                  # assembleDebug
#   tools/build-docker.sh assembleRelease
#   tools/build-docker.sh lint
#   tools/build-docker.sh assembleDebug --stacktrace
#
# Why a script and not a bare `docker run`: a debug APK must be signed with the
# SAME debug key every time, or Android refuses to install it over the previous
# build ("INSTALL_FAILED_UPDATE_INCOMPATIBLE"). The default debug keystore lives
# at $HOME/.android/debug.keystore; an ephemeral container HOME would mint a new
# one per run, so the host keystore is mounted in and reused. Mounting the repo
# at its own absolute path keeps the native build (app/.cxx) cache valid, and the
# container runs as your UID/GID so outputs and caches are never left root-owned.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ANDROID_DIR="$(cd "$HERE/.." && pwd)"
REPO="$(cd "$ANDROID_DIR/.." && pwd)"
IMAGE="eclipse-temurin:21-jdk"

# SDK: environment first, then Android/local.properties (the path the build reads).
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$SDK" ] && [ -f "$ANDROID_DIR/local.properties" ]; then
    SDK="$(sed -n 's/^sdk\.dir=//p' "$ANDROID_DIR/local.properties")"
fi
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
    echo "Android SDK not found — set ANDROID_HOME or sdk.dir in Android/local.properties." >&2
    exit 1
fi
SDK="$(cd "$SDK" && pwd)"

GRADLE_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
mkdir -p "$GRADLE_HOME"

# The debug keystore that makes updates install over previous debug builds.
# AGP finds it via the JVM's user.home, NOT the HOME env var, so the container
# is told user.home=/tmp/container-home and the host keystore is mounted there.
DEBUG_KEYSTORE="$HOME/.android/debug.keystore"
if [ ! -f "$DEBUG_KEYSTORE" ]; then
    echo "→ no $DEBUG_KEYSTORE; creating the default debug keystore (keytool)"
    mkdir -p "$(dirname "$DEBUG_KEYSTORE")"
    keytool -genkeypair -keystore "$DEBUG_KEYSTORE" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US" >/dev/null
fi

[ "$#" -gt 0 ] || set -- assembleDebug

echo "→ gradle $* (SDK: $SDK, debug key: $DEBUG_KEYSTORE)"
docker run --rm \
    --user "$(id -u):$(id -g)" \
    -e HOME=/tmp/container-home \
    -e GRADLE_USER_HOME=/gradle-cache \
    -v "$REPO":"$REPO" \
    -v "$GRADLE_HOME":/gradle-cache \
    -v "$SDK":"$SDK":ro \
    -v "$DEBUG_KEYSTORE":/tmp/container-home/.android/debug.keystore:ro \
    -w "$ANDROID_DIR" \
    "$IMAGE" bash -c '
        set -euo pipefail
        mkdir -p "$HOME"
        # Pin user.home so AGP finds the mounted debug keystore, and use the image JDK,
        # not the host path pinned in ~/.gradle/gradle.properties.
        exec ./gradlew "$@" --console=plain \
            "-Dorg.gradle.java.home=$JAVA_HOME" \
            "-Duser.home=$HOME"
    ' -- "$@"
