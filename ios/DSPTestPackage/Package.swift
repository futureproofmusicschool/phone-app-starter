// swift-tools-version:5.9
// This package exists only so the pure DSP files can be unit tested with
// `swift test` on a Mac without the Xcode project (see
// ../../scripts/test-ios-dsp.sh). It lives in its own folder so that
// opening the ios folder in Xcode opens the app, not this package.
// The script copies the app's own DSP and test files into Sources and Tests
// each time it runs. Those copies are not kept in Git: edit the originals.
import PackageDescription

let package = Package(
    name: "PocketStudioDSP",
    platforms: [.macOS(.v13), .iOS(.v17)],
    targets: [
        .target(name: "PocketStudioDSP"),
        .testTarget(name: "PocketStudioDSPTests", dependencies: ["PocketStudioDSP"]),
    ]
)
