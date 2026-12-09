// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "Tray",
    platforms: [.macOS(.v14)],
    products: [
        .library(name: "TrayCore", targets: ["TrayCore"]),
        .executable(name: "Tray", targets: ["TrayApp"]),
    ],
    targets: [
        .target(
            name: "TrayCore",
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
        .executableTarget(
            name: "TrayApp",
            dependencies: ["TrayCore"],
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
        .testTarget(
            name: "TrayCoreTests",
            dependencies: ["TrayCore"],
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
    ]
)
