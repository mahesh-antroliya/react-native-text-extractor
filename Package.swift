// swift-tools-version: 6.0
import PackageDescription

// Used by React Native's Swift Package Manager linking (0.87 and later). Apps that use CocoaPods
// get the podspec instead. The React Native packages are resolved from
// build/generated/autolinking/libs/ReactNativeTextExtractor in the app.
let package = Package(
    name: "ReactNativeTextExtractor",
    platforms: [.iOS(.v15)],
    products: [
        .library(name: "ReactNativeTextExtractor", targets: ["ReactNativeTextExtractor"]),
    ],
    dependencies: [
        .package(name: "ReactNative", path: "../../../../xcframeworks"),
        .package(name: "React-GeneratedCode", path: "../../../ios"),
    ],
    targets: [
        // A target cannot mix Swift and Objective-C++.
        .target(
            name: "ReactNativeTextExtractorCore",
            path: "ios/Core",
            linkerSettings: [
                .linkedFramework("UIKit"),
                .linkedFramework("Vision"),
                .linkedFramework("VisionKit"),
                .linkedFramework("ImageIO"),
            ]
        ),
        .target(
            name: "ReactNativeTextExtractor",
            dependencies: [
                "ReactNativeTextExtractorCore",
                .product(name: "ReactHeaders", package: "ReactNative"),
                .product(name: "ReactNativeHeaders", package: "ReactNative"),
                .product(name: "ReactNativeDependenciesHeaders", package: "ReactNative"),
                .product(name: "ReactAppHeaders", package: "React-GeneratedCode"),
            ],
            path: "ios/Bridge",
            publicHeadersPath: ".",
            cxxSettings: [
                .define("DEBUG", .when(configuration: .debug)),
                .define("NDEBUG", .when(configuration: .release)),
            ]
        ),
    ],
    swiftLanguageModes: [.v5],
    cxxLanguageStandard: .cxx20
)
