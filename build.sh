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
app="$PWD/build/macos/npmup.app"
mkdir -p "$(dirname "$binary")" "$app/Contents/MacOS"

"$native_image" \
    --enable-native-access=ALL-UNNAMED \
    --initialize-at-build-time=niui.mac.Fn \
    -H:IncludeLocales=en,zh,ja,ko \
    -cp "$classpath" \
    -o "$binary" \
    npmup.Npmup

install -m 755 "$binary" "$app/Contents/MacOS/npmup"
cat > "$app/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleIdentifier</key>
    <string>io.github.cbdyzj.npmup</string>
    <key>CFBundleName</key>
    <string>npmup</string>
    <key>CFBundleDisplayName</key>
    <string>npmup</string>
    <key>CFBundleExecutable</key>
    <string>npmup</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>0.1.0</string>
    <key>CFBundleVersion</key>
    <string>1</string>
    <key>CFBundleDevelopmentRegion</key>
    <string>en</string>
    <key>CFBundleLocalizations</key>
    <array>
        <string>en</string>
        <string>zh-Hans</string>
        <string>ja</string>
        <string>ko</string>
    </array>
    <key>NSHighResolutionCapable</key>
    <true/>
</dict>
</plist>
PLIST

plutil -lint "$app/Contents/Info.plist"
codesign --force --sign - "$app"
codesign --verify --strict "$app"
printf '\nBinary: %s\nApp: %s\n' "$binary" "$app"
