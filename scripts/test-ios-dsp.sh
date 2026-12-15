#!/bin/sh
# Runs the iOS DSP unit tests with `swift test`, no Xcode project needed.
# With full Xcode installed this is a plain `swift test`. With only the
# Command Line Tools, the Swift Testing framework lives in a side folder,
# so this script points the compiler at it.
set -eu
cd "$(dirname "$0")/../ios/DSPTestPackage"
BUILD_DIR="${SWIFT_BUILD_DIR:-.build}"

# Copy the app's own DSP and test files in, fresh each time, so they are
# always the ones the app uses. The copies are ignored by Git.
rm -rf Sources Tests
mkdir -p Sources Tests
cp -R ../PocketStudio/DSP Sources/PocketStudioDSP
cp -R ../PocketStudioTests Tests/PocketStudioDSPTests

CLT_FRAMEWORKS=/Library/Developer/CommandLineTools/Library/Developer/Frameworks
if xcode-select -p 2>/dev/null | grep -q CommandLineTools && [ -d "$CLT_FRAMEWORKS/Testing.framework" ]; then
  exec swift test --scratch-path "$BUILD_DIR" \
    -Xswiftc -F -Xswiftc "$CLT_FRAMEWORKS" \
    -Xlinker -F -Xlinker "$CLT_FRAMEWORKS" \
    -Xlinker -rpath -Xlinker "$CLT_FRAMEWORKS" "$@"
fi
exec swift test --scratch-path "$BUILD_DIR" "$@"
