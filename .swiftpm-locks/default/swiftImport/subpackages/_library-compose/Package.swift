// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "_library-compose",
  platforms: [
    .iOS("15.0")
  ],
  products: [
    .library(
      name: "_library-compose",
      type: .none,
      targets: ["_library-compose"]
    )
  ],
  dependencies: [
  ],
  targets: [
    .target(
      name: "_library-compose",
      dependencies: [
      ]
    )
  ]
)
