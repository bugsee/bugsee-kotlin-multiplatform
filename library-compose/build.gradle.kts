import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    // Only the Compose compiler: the Compose Multiplatform plugin would tie the Compose
    // dependencies to the sample's version (see compose-multiplatform-libraries in the catalog).
    // The module's own code has no @Composable; its iOS tests compose content (runComposeUiTest).
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.vanniktech.mavenPublish)
}

// Match :library exactly so the artifacts ship in lockstep.
// RELEASE=true flips off the -SNAPSHOT suffix; see :library/build.gradle.kts for the rationale.

val isReleaseBuild: Boolean =
    (System.getenv("RELEASE") ?: project.findProperty("RELEASE")?.toString() ?: "false").toBoolean()
val libraryVersionName: String = rootProject.file("version.txt").readLines().first().trim() +
        if (isReleaseBuild) "" else "-SNAPSHOT"

group = providers.gradleProperty("LIB_GROUP").get()
version = libraryVersionName

println("[:library-compose] Release build: $isReleaseBuild  —  version: $version")

tasks.withType<KotlinCompile> {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_1_8)
}

kotlin {
    explicitApi()
    applyDefaultHierarchyTemplate()

    // The Android-KMP library plugin builds and publishes a single Android variant.
    android {
        namespace = "com.bugsee.kmp.compose"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_1_8)
        }
    }

    // iOS target set MUST match :library (this module depends on it), so device + both simulator
    // slices are all published.
    iosArm64()
    iosX64()
    iosSimulatorArm64 {
        // The view hierarchy reaches compose-ui internals; a test binary linked against another
        // Compose Multiplatform version (bugsee.test.composeVersion, below) reports what klib
        // partial linkage could not link.
        binaries.withType<TestExecutable>().configureEach {
            freeCompilerArgs += "-Xpartial-linkage-loglevel=WARNING"
        }
    }

    sourceSets {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            freeCompilerArgs.add("-Xexpect-actual-classes")
        }

        all {
            languageSettings.apply {
                optIn("kotlinx.cinterop.ExperimentalForeignApi")
                optIn("com.bugsee.kmp.internal.BugseeInternalApi")
            }
        }

        commonMain {
            dependencies {
                // The iOS view hierarchy answers through the main library's wrapper adapter
                // (BugseeManagedHierarchy). `implementation` (not `api`): consumers add
                // bugsee-kotlin-multiplatform themselves; this library does not re-export it.
                implementation(project(":library"))
                // Modifier.Node classes only, no @Composable. The oldest supported version; apps
                // resolve their own.
                implementation(libs.compose.lib.ui)
            }
        }
        androidMain {
            dependencies {
                // Modifier.bugseeTag on Android is the SDK's own: its Compose walker reads the
                // SDK's BugseeTagKey. Its Compose dependency is compileOnly, so it brings no
                // Compose version.
                implementation(libs.bugsee.android.compose)
            }
        }
        iosTest {
            dependencies {
                implementation(libs.kotlin.test)
                // runComposeUiTest: a real Compose runtime for the view hierarchy tests.
                implementation(libs.compose.lib.foundation)
                implementation(libs.compose.lib.ui.test)
            }
        }
    }
}

tasks.withType<AbstractTestTask> {
    outputs.upToDateWhen { false }
    testLogging {
        events("passed", "skipped", "failed")
    }
}

// The library is compiled against one Compose Multiplatform version, apps run another. With
// -Pbugsee.test.composeVersion=<version> the iOS simulator tests are linked against that version
// instead, so the Compose view hierarchy runs as it would in such an app:
// scripts/test-compose-versions.sh. Only the groups versioned with Compose Multiplatform itself
// are moved; the -internal groups (collection, annotation, ...) have their own versions and follow
// from these.
val composeVersionedGroups = setOf(
    "org.jetbrains.compose.runtime",
    "org.jetbrains.compose.ui",
    "org.jetbrains.compose.foundation",
    "org.jetbrains.compose.animation",
)
providers.gradleProperty("bugsee.test.composeVersion").orNull?.let { composeVersion ->
    configurations.matching { it.name.startsWith("iosSimulatorArm64Test") }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group in composeVersionedGroups) {
                useVersion(composeVersion)
                because("bugsee.test.composeVersion")
            }
        }
    }
}

// Maven Central publishing — same conventions as :library.
// Required local setup (~/.gradle/gradle.properties keys, GPG key export, publish
// commands) is documented at the top of the mavenPublishing block in :library/build.gradle.kts.
mavenPublishing {
    publishToMavenCentral()

    // Sign only when a signing key is configured, so local smoke tests
    // (./gradlew :library-compose:publishToMavenLocal) work without GPG keys.
    // Classic keyring locally, in-memory key on CI — see :library/build.gradle.kts.
    if (providers.gradleProperty("signing.keyId").isPresent ||
        providers.gradleProperty("signingInMemoryKey").isPresent
    ) {
        signAllPublications()
    }

    // Final coordinates: com.bugsee:bugsee-kotlin-multiplatform-compose:<version>
    coordinates("com.bugsee", "bugsee-kotlin-multiplatform-compose", version.toString())

    pom {
        name.set("Bugsee Kotlin Multiplatform Compose")
        description.set("Compose Multiplatform view hierarchy for Bugsee: Modifier.bugseeTag, and the Compose tree on iOS. Requires bugsee-kotlin-multiplatform.")
        inceptionYear.set("2026")
        url.set("https://bugsee.com")

        licenses {
            license {
                name = "MIT License"
                url = "https://opensource.org/licenses/MIT"
            }
        }

        developers {
            developer {
                id.set("bugsee")
                name.set("Bugsee, Inc")
                email.set("support@bugsee.com")
                url.set("https://bugsee.com")
            }
        }

        scm {
            url = "https://bugsee.com/"
        }
    }
}
