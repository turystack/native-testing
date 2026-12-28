// swift-tools-version: 6.0

import PackageDescription

/// The native test harness of `@turystack/native-testing` on iOS: what the web's
/// `@turystack/react-testing` gives a spec, for a SwiftUI screen. It mounts a view under
/// native-ui's provider (theme, locale, colour scheme, permissions), answers Molda's transport from
/// memory (`StubTransport`) and builds a refusal exactly as a generated client throws it
/// (`apiFailure`, `networkFailure`).
///
/// The manifest sits in `ios/NativeTesting/`, not in `ios/`: a package's identity is its folder's
/// name, and native-ui's is already `ios`, so an app that depends on both by path would fail with
/// "Conflicting identity for ios". Depend on it as
/// `.package(path: "<…>/native-testing/ios/NativeTesting")`, product `NativeTesting`, from a
/// test target only.
let package = Package(
    name: "NativeTesting",
    defaultLocalization: "en",
    // native-ui's floor: it is iOS-only, so the harness runs on an iOS simulator, never on the Mac.
    platforms: [.iOS(.v18)],
    products: [
        .library(name: "NativeTesting", targets: ["NativeTesting"]),
    ],
    dependencies: [
        // TuryProvider, TuryThemeValues, TuryFormatDefaults; it brings native-i18n's words.
        .package(path: "../../../native-ui/ios"),
        // HTTPTransport, HTTPResponse, ApiError and MoldaError: what a generated client runs on.
        .package(path: "../../../native-molda/runtime/swift"),
    ],
    targets: [
        .target(
            name: "NativeTesting",
            dependencies: [
                .product(name: "NativeUI", package: "ios"),
                .product(name: "MoldaRuntime", package: "swift"),
            ],
            swiftSettings: [.swiftLanguageMode(.v6)]
        ),
        .testTarget(
            name: "NativeTestingTests",
            dependencies: [
                "NativeTesting",
                .product(name: "NativeUI", package: "ios"),
                .product(name: "MoldaRuntime", package: "swift"),
            ],
            swiftSettings: [.swiftLanguageMode(.v6)]
        ),
    ]
)
