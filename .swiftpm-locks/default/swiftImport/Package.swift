// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "KotlinMultiplatformLinkedPackage",
  platforms: [
    .iOS("15.0")
  ],
  products: [
    .library(
      name: "KotlinMultiplatformLinkedPackage",
      type: .none,
      targets: ["KotlinMultiplatformLinkedPackage"]
    )
  ],
  dependencies: [
    .package(path: "subpackages/_composeApp"),
    .package(path: "subpackages/_library"),
    .package(path: "subpackages/_library-compose"),
    .package(path: "subpackages/_library-feedback"),
    .package(path: "subpackages/_library-protect"),
    .package(path: "subpackages/_library_feedback")
  ],
  targets: [
    .target(
      name: "KotlinMultiplatformLinkedPackage",
      dependencies: [
        .product(name: "_composeApp", package: "_composeApp"),
        .product(name: "_library", package: "_library"),
        .product(name: "_library-compose", package: "_library-compose"),
        .product(name: "_library-feedback", package: "_library-feedback"),
        .product(name: "_library-protect", package: "_library-protect"),
        .product(name: "_library_feedback", package: "_library_feedback")
      ]
    )
  ]
)
