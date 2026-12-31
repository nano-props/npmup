#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
if [[ "$(uname -s)" != Darwin || "$(uname -m)" != arm64 ]]; then
    printf 'npmup requires macOS on Apple silicon.\n' >&2
    exit 1
fi

graal_home=${GRAALVM_HOME:-${JAVA_HOME:-}}
if [[ -n "$graal_home" && -x "$graal_home/bin/native-image" ]]; then
    native_image="$graal_home/bin/native-image"
    export JAVA_HOME="$graal_home"
else
    native_image=$(command -v native-image) || {
        printf 'Set GRAALVM_HOME to GraalVM for JDK 25, or add native-image to PATH.\n' >&2
        exit 1
    }
fi

./gradlew installDist "$@"
classpath=
for jar in "$PWD"/build/install/npmup/lib/*.jar; do
    classpath="${classpath:+$classpath:}$jar"
done

binary="$PWD/build/native/npmup"
app="$PWD/build/macos/NPMUP.app"
mkdir -p "$(dirname "$binary")" "$(dirname "$app")"

"$native_image" \
    --enable-native-access=ALL-UNNAMED \
    --initialize-at-build-time=niui.mac.Fn \
    -H:IncludeLocales=en,zh,ja,ko \
    -cp "$classpath" \
    -o "$binary" \
    npmup.Npmup

app_version=$("$binary" --version)
staging=$(mktemp -d "$(dirname "$app")/.npmup.XXXXXX")
trap 'rm -rf -- "$staging"' EXIT
bundle="$staging/NPMUP.app"
iconset="$staging/AppIcon.iconset"
mkdir -p "$bundle/Contents/MacOS" "$bundle/Contents/Resources" "$iconset"
for size in 16 32 128 256 512; do
    retina=$((size * 2))
    sips -z "$size" "$size" assets/AppIcon.png --out "$iconset/icon_${size}x${size}.png" >/dev/null
    sips -z "$retina" "$retina" assets/AppIcon.png --out "$iconset/icon_${size}x${size}@2x.png" >/dev/null
done
iconutil -c icns "$iconset" -o "$bundle/Contents/Resources/AppIcon.icns"

install -m 755 "$binary" "$bundle/Contents/MacOS/npmup"
plist="$bundle/Contents/Info.plist"
install -m 644 assets/Info.plist "$plist"
plutil -insert CFBundleShortVersionString -string "$app_version" "$plist"

plutil -lint "$plist"
codesign --force --sign - "$bundle"
rm -rf -- "$app"
mv -- "$bundle" "$app"
codesign --verify --strict "$app"
printf '\nBinary: %s\nApp: %s\n' "$binary" "$app"
