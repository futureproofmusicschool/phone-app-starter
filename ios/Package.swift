// swift-tools-version:5.9
// This package exists only so the pure DSP files can be unit tested with
// `swift test` on a Mac without opening Xcode. The app itself is built from
// PocketStudio.xcodeproj. See ../scripts/test-ios-dsp.sh.
import PackageDescription

let package = Package(
    name: "PocketStudioDSP",
    platforms: [.macOS(.v13), .iOS(.v17)],
    targets: [
        .target(name: "PocketStudioDSP", path: "PocketStudio/DSP"),
        .testTarget(name: "PocketStudioDSPTests", dependencies: ["PocketStudioDSP"], path: "PocketStudioTests"),
    ]
)
