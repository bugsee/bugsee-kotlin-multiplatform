package com.bugsee.kmp

import com.bugsee.kmp.internal.Platform
import com.bugsee.kmp.internal.PlatformInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BugseeLaunchOptionsTest {

    private val isAndroid = PlatformInfo.getPlatformType() == Platform.ANDROID

    // --- defaults ---

    @Test
    fun `defaults match the native SDK manifests`() {
        val options = BugseeLaunchOptions()

        assertEquals(60, options.duration)
        assertFalse(options.reportingTriggerByShake)
        assertFalse(options.reportingTriggerByScreenshot)
        // Android only; on iOS it reports the Android default.
        assertFalse(options.reportingTriggerByNotification)
        assertEquals(BugseeFrameRate.High, options.captureVideoFrameRate)
        assertEquals(BugseeLogLevel.Verbose, options.captureLogsLevel)
        assertEquals(BugseeSeverity.Blocker, options.reportingDefaultCrashPriority)
        assertEquals(0.01f, options.performanceSampleRate)
        assertEquals(150, options.maxDataSize)
    }

    @Test
    fun `defaults differ per platform where the SDKs differ`() {
        val options = BugseeLaunchOptions()

        assertEquals(!isAndroid, options.captureVideoAdaptive)
    }

    @Test
    fun `options of the other platform report that platform's default`() {
        val options = BugseeLaunchOptions()

        // Android only
        assertTrue(options.ndkDetectAndReport)
        assertEquals(BugseeMemoryLeakMode.Fast, options.detectMemoryLeaksMode)
        // iOS only
        assertFalse(options.captureAVPlayer)
        assertNull(options.buildTarget)
        assertEquals(BugseeCrashHandlerType.MachAndBSD, options.captureCrashHandlerType)
    }

    // --- toMap ---

    @Test
    fun `toMap sends every default the current platform knows`() {
        val map = BugseeLaunchOptions().toMap()

        BugseeOptionsSpec.defaults(isAndroid).keys.forEach { key ->
            assertTrue(key in map, "missing default for $key")
        }
        assertEquals(60, map[BugseeOptions.Duration])
        assertEquals(150, map[BugseeOptions.MaxDataSize])
    }

    @Test
    fun `toMap never sends options of the other platform`() {
        val options = BugseeLaunchOptions()
        options.ndkDetectAndReport = false
        options.captureAVPlayer = true

        val map = options.toMap()

        if (isAndroid) {
            assertEquals(false, map[BugseeOptions.NdkDetectAndReport])
            assertFalse(BugseeOptions.CaptureAVPlayer in map)
        } else {
            assertEquals(true, map[BugseeOptions.CaptureAVPlayer])
            assertFalse(BugseeOptions.NdkDetectAndReport in map)
        }
        // The getter still returns what was set
        assertFalse(options.ndkDetectAndReport)
        assertTrue(options.captureAVPlayer)
    }

    @Test
    fun `toMap sends set values`() {
        val options = BugseeLaunchOptions()
        options.duration = 120
        options.captureNetwork = false
        options.captureVideoScale = 0.5f

        val map = options.toMap()

        assertEquals(120, map[BugseeOptions.Duration])
        assertEquals(false, map[BugseeOptions.CaptureNetwork])
        assertEquals(0.5f, map[BugseeOptions.CaptureVideoScale])
    }

    @Test
    fun `toMap sends enums as Android constant names or iOS Int values`() {
        val options = BugseeLaunchOptions()
        options.captureVideoFrameRate = BugseeFrameRate.Low
        options.reportingDefaultBugPriority = BugseeSeverity.VeryLow

        val map = options.toMap()

        if (isAndroid) {
            assertEquals("Low", map[BugseeOptions.CaptureVideoFrameRate])
            assertEquals("VeryLow", map[BugseeOptions.ReportingDefaultBugPriority])
        } else {
            assertEquals(1, map[BugseeOptions.CaptureVideoFrameRate])
            assertEquals(1, map[BugseeOptions.ReportingDefaultBugPriority])
        }
    }

    @Test
    fun `toMap carries no wrapper metadata`() {
        val map = BugseeLaunchOptions().toMap()

        // Both SDKs get it from the adapter registered with setWrapper (BugseeWrapperAdapter tests).
        assertFalse(ANDROID_WRAPPER_KEY in map)
        assertFalse("wrapper_info" in map)
    }

    // --- nullable string options ---

    @Test
    fun `a nullable option is sent only once set`() {
        val options = BugseeLaunchOptions()
        assertFalse(BugseeOptions.BuildTarget in options.toMap())

        options.buildTarget = "Release"
        assertEquals("Release", options.buildTarget)
        assertEquals(!isAndroid, BugseeOptions.BuildTarget in options.toMap())

        options.buildTarget = null
        assertNull(options.buildTarget)
        assertFalse(BugseeOptions.BuildTarget in options.toMap())
    }

    // --- custom options and raw maps ---

    @Test
    fun `custom options pass through unchanged`() {
        val options = BugseeLaunchOptions()
        options.setCustomOption("com.bugsee.option.\$\$ENDPOINT", "https://example.com")
        options.setCustomOption("myKey", 42)

        val map = options.toMap()

        assertEquals("https://example.com", map["com.bugsee.option.\$\$ENDPOINT"])
        assertEquals(42, map["myKey"])
    }

    @Test
    fun `a custom option that is not a string boolean or finite number is dropped`() {
        val options = BugseeLaunchOptions(mapOf("customEnum" to BugseeFrameRate.High, "customList" to listOf(1), "custom" to "value"))
        options.setCustomOption("customObject", Any())
        options.setCustomOption("customNaN", Double.NaN)
        options.setCustomOption("customInfinity", Float.POSITIVE_INFINITY)

        val map = options.toMap()

        assertFalse("customEnum" in map)
        assertFalse("customList" in map)
        assertFalse("customObject" in map)
        assertFalse("customNaN" in map)
        assertFalse("customInfinity" in map)
        assertEquals("value", map["custom"])
    }

    @Test
    fun `a custom option with a known key sets the property`() {
        val options = BugseeLaunchOptions()
        options.setCustomOption(BugseeOptions.Duration, 30)

        assertEquals(30, options.duration)
        assertEquals(30, options.toMap()[BugseeOptions.Duration])
    }

    @Test
    fun `wrapper info cannot be overridden`() {
        val options = BugseeLaunchOptions()
        options.setCustomOption("wrapper_info", "fake")
        options.setCustomOption(ANDROID_WRAPPER_KEY, "fake")

        val map = options.toMap()
        assertFalse(ANDROID_WRAPPER_KEY in map)
        assertFalse("wrapper_info" in map)
    }

    @Test
    fun `raw map sets properties and keeps unknown keys`() {
        val options = BugseeLaunchOptions(
            mapOf(
                BugseeOptions.Duration to 45.0, // numbers are coerced
                BugseeOptions.CaptureVideoFrameRate to "medium", // enums resolve by name
                BugseeOptions.CaptureLogs to false,
                "custom" to "value",
            )
        )

        assertEquals(45, options.duration)
        assertEquals(BugseeFrameRate.Medium, options.captureVideoFrameRate)
        assertFalse(options.captureLogs)
        assertEquals("value", options.toMap()["custom"])
    }

    @Test
    fun `invalid raw values fall back to the default`() {
        val options = BugseeLaunchOptions(
            mapOf(
                BugseeOptions.CaptureLogs to "yes",
                BugseeOptions.CaptureVideoFrameRate to "Ultra",
            )
        )

        assertTrue(options.captureLogs)
        assertEquals(BugseeFrameRate.High, options.captureVideoFrameRate)
    }

    @Test
    fun `invalid raw values are not sent to the native SDK`() {
        val map = BugseeLaunchOptions(
            mapOf(
                BugseeOptions.CaptureLogs to "yes",
                BugseeOptions.Duration to "long",
                BugseeOptions.CaptureVideoFrameRate to BugseeVideoQuality.High, // wrong enum
            )
        ).toMap()

        assertEquals(true, map[BugseeOptions.CaptureLogs])
        assertEquals(60, map[BugseeOptions.Duration])
        assertEquals(if (isAndroid) "High" else 3, map[BugseeOptions.CaptureVideoFrameRate])
    }

    @Test
    fun `an invalid value keeps the previous one`() {
        val options = BugseeLaunchOptions()
        options.duration = 30
        options.setCustomOption(BugseeOptions.Duration, "forever")

        assertEquals(30, options.duration)
        assertEquals(30, options.toMap()[BugseeOptions.Duration])
    }

    @Test
    fun `numbers are converted to the option type`() {
        val options = BugseeLaunchOptions(
            mapOf(
                BugseeOptions.CaptureVideoScale to 1, // Int for a Float option
                BugseeOptions.Duration to 45L,
            )
        )
        val map = options.toMap()

        assertEquals(1.0f, map[BugseeOptions.CaptureVideoScale])
        assertEquals(45, map[BugseeOptions.Duration])
    }

    @Test
    fun `every enum option is sent in the native representation`() {
        val map = BugseeLaunchOptions().toMap()
        val enumKeys = BugseeOptionsSpec.types
            .filterValues { it is BugseeOptionType.EnumType }
            .keys
            .filter { it in BugseeOptionsSpec.knownKeys(isAndroid) }

        assertTrue(enumKeys.isNotEmpty())
        enumKeys.forEach { key ->
            val value = map[key]
            if (isAndroid) {
                assertTrue(value is String, "$key should be sent as a constant name, was $value")
            } else {
                assertTrue(value is Int, "$key should be sent as an Int, was $value")
            }
        }
    }

    // --- number ranges ---

    @Test
    fun `an Int option rejects a number outside the Int range or not finite`() {
        listOf<Number>(
            3_000_000_000L,
            -3_000_000_000L,
            Int.MAX_VALUE.toLong() + 1,
            Int.MIN_VALUE.toLong() - 1,
            3e9,
            Int.MAX_VALUE + 0.5,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
        ).forEach { value ->
            val options = BugseeLaunchOptions()
            options.duration = 30
            options.setCustomOption(BugseeOptions.Duration, value)

            assertEquals(30, options.duration, "after $value")
            assertEquals(30, options.toMap()[BugseeOptions.Duration], "sent after $value")
        }
    }

    @Test
    fun `an Int option accepts the ends of the Int range and drops a fraction`() {
        fun duration(value: Number) = BugseeLaunchOptions(mapOf(BugseeOptions.Duration to value)).duration

        assertEquals(Int.MAX_VALUE, duration(Int.MAX_VALUE.toLong()))
        assertEquals(Int.MIN_VALUE, duration(Int.MIN_VALUE.toLong()))
        assertEquals(Int.MAX_VALUE, duration(Int.MAX_VALUE.toDouble()))
        assertEquals(Int.MIN_VALUE, duration(Int.MIN_VALUE.toDouble()))
        assertEquals(45, duration(45.9))
        assertEquals(-45, duration(-45.9))
    }

    @Test
    fun `a Float option rejects NaN or infinity or a number outside the Float range or too close to 0`() {
        listOf<Number>(
            Float.NaN,
            Double.NaN,
            Float.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            1e39,
            -1e39,
            1e-50,
            -1e-50,
        ).forEach { value ->
            val options = BugseeLaunchOptions()
            options.performanceSampleRate = 0.5f
            options.setCustomOption(BugseeOptions.PerformanceSampleRate, value)

            assertEquals(0.5f, options.performanceSampleRate, "after $value")
            assertEquals(0.5f, options.toMap()[BugseeOptions.PerformanceSampleRate], "sent after $value")
        }
    }

    @Test
    fun `a Float option accepts the ends of the Float range and zero and the smallest Float`() {
        fun sampleRate(value: Number) = BugseeLaunchOptions(mapOf(BugseeOptions.PerformanceSampleRate to value)).performanceSampleRate

        assertEquals(Float.MAX_VALUE, sampleRate(Float.MAX_VALUE.toDouble()))
        assertEquals(-Float.MAX_VALUE, sampleRate(-Float.MAX_VALUE.toDouble()))
        assertEquals(0f, sampleRate(0f))
        assertTrue(sampleRate(-0.0) == 0f) // -0.0f: equals() tells it from 0f
        assertEquals(Float.MIN_VALUE, sampleRate(Float.MIN_VALUE.toDouble()))
        assertEquals(-Float.MIN_VALUE, sampleRate(-Float.MIN_VALUE.toDouble()))
        assertEquals(Float.MIN_VALUE, sampleRate(1e-45)) // below Float.MIN_VALUE, rounds up to it
        assertEquals(0.5f, sampleRate(0.5))
    }

    @Test
    fun `the Float property rejects NaN`() {
        val options = BugseeLaunchOptions()
        options.performanceSampleRate = Float.NaN

        assertEquals(0.01f, options.performanceSampleRate)
    }

    @Test
    fun `an enum option rejects a number outside the Int range`() {
        // 4_294_967_297 wrapped to 1, BugseeFrameRate.Low.
        val options = BugseeLaunchOptions(mapOf(BugseeOptions.CaptureVideoFrameRate to 4_294_967_297L))

        assertEquals(BugseeFrameRate.High, options.captureVideoFrameRate)
    }

    @Test
    fun `an enum option rejects a number that is not whole`() {
        // Each of them became 0, BugseeVideoQuality.Default; 1.5 became 1, Medium.
        listOf<Number>(Double.NaN, 0.7, -0.5, 1.5).forEach { value ->
            val options = BugseeLaunchOptions()
            options.captureVideoQuality = BugseeVideoQuality.High
            options.setCustomOption(BugseeOptions.CaptureVideoQuality, value)

            assertEquals(BugseeVideoQuality.High, options.captureVideoQuality, "after $value")
        }
    }

    @Test
    fun `an enum option accepts a whole number of any type`() {
        listOf<Number>(1, 1L, 1.0, 1.0f).forEach { value ->
            val options = BugseeLaunchOptions(mapOf(BugseeOptions.CaptureVideoQuality to value))

            assertEquals(BugseeVideoQuality.Medium, options.captureVideoQuality, "after $value")
        }
    }

    @Test
    fun `a rejected number is logged`() {
        val errors = mutableListOf<String>()
        val store = BugseeLaunchOptionsStore(logError = { errors += it })

        store.put(BugseeOptions.Duration, 3_000_000_000L)

        assertEquals(
            "Ignoring launch option ${BugseeOptions.Duration}: Long value '3000000000' does not fit the option on this platform",
            errors.single(),
        )
    }

    // --- unsigned numbers ---

    @Test
    fun `an Int option accepts an unsigned number in the Int range`() {
        fun duration(value: Any) = BugseeLaunchOptions(mapOf(BugseeOptions.Duration to value)).duration

        assertEquals(30, duration(30.toUByte()))
        assertEquals(30, duration(30.toUShort()))
        assertEquals(30, duration(30u))
        assertEquals(30, duration(30uL))
        assertEquals(255, duration(UByte.MAX_VALUE))
        assertEquals(65_535, duration(UShort.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, duration(Int.MAX_VALUE.toUInt()))
        assertEquals(Int.MAX_VALUE, duration(Int.MAX_VALUE.toULong()))
    }

    @Test
    fun `an Int option rejects an unsigned number outside the Int range`() {
        listOf<Any>(
            4_294_967_341uL, // wrapped to an Int, 45
            Int.MAX_VALUE.toUInt() + 1u,
            UInt.MAX_VALUE,
            Int.MAX_VALUE.toULong() + 1uL,
            Long.MAX_VALUE.toULong(),
            Long.MAX_VALUE.toULong() + 1uL,
            ULong.MAX_VALUE,
        ).forEach { value ->
            val options = BugseeLaunchOptions()
            options.duration = 30
            options.setCustomOption(BugseeOptions.Duration, value)

            assertEquals(30, options.duration, "after $value")
            assertEquals(30, options.toMap()[BugseeOptions.Duration], "sent after $value")
        }
    }

    @Test
    fun `a Float option accepts any unsigned number`() {
        fun sampleRate(value: Any) = BugseeLaunchOptions(mapOf(BugseeOptions.PerformanceSampleRate to value)).performanceSampleRate

        assertEquals(1f, sampleRate(1.toUByte()))
        assertEquals(1f, sampleRate(1.toUShort()))
        assertEquals(1f, sampleRate(1u))
        assertEquals(1f, sampleRate(1uL))
        assertEquals(0f, sampleRate(0u))
        assertEquals(UInt.MAX_VALUE.toFloat(), sampleRate(UInt.MAX_VALUE))
        assertEquals(Long.MAX_VALUE.toFloat(), sampleRate(Long.MAX_VALUE.toULong()))
        assertEquals(ULong.MAX_VALUE.toFloat(), sampleRate(ULong.MAX_VALUE))
    }

    @Test
    fun `an enum option accepts an unsigned native value`() {
        listOf<Any>(1.toUByte(), 1.toUShort(), 1u, 1uL).forEach { value ->
            val options = BugseeLaunchOptions(mapOf(BugseeOptions.CaptureVideoQuality to value))

            assertEquals(BugseeVideoQuality.Medium, options.captureVideoQuality, "after $value")
        }
    }

    @Test
    fun `an enum option rejects an unsigned number outside the Int range`() {
        // Wrapped to an Int, 4_294_967_297 would be 1, BugseeFrameRate.Low; the others -1.
        listOf<Any>(4_294_967_297uL, UInt.MAX_VALUE, ULong.MAX_VALUE).forEach { value ->
            val options = BugseeLaunchOptions(mapOf(BugseeOptions.CaptureVideoFrameRate to value))

            assertEquals(BugseeFrameRate.High, options.captureVideoFrameRate, "after $value")
        }
    }

    @Test
    fun `a rejected unsigned number is logged`() {
        val errors = mutableListOf<String>()
        val store = BugseeLaunchOptionsStore(logError = { errors += it })

        store.put(BugseeOptions.Duration, 3_000_000_000u)

        assertEquals(
            "Ignoring launch option ${BugseeOptions.Duration}: UInt value '3000000000' does not fit the option on this platform",
            errors.single(),
        )
    }

    // --- enum values ---

    @Test
    fun `enums accept native Int values`() {
        val options = BugseeLaunchOptions(
            mapOf(
                BugseeOptions.CaptureVideoFrameRate to 1,
                BugseeOptions.ReportingDefaultBugPriority to 5,
                BugseeOptions.CaptureLogsLevel to 1,
            )
        )

        assertEquals(BugseeFrameRate.Low, options.captureVideoFrameRate)
        assertEquals(BugseeSeverity.Blocker, options.reportingDefaultBugPriority)
        assertEquals(BugseeLogLevel.Error, options.captureLogsLevel)
    }

    @Test
    fun `enums accept the native constant names of both SDKs`() {
        val options = BugseeLaunchOptions(
            mapOf(
                BugseeOptions.ReportingDefaultBugPriority to "Low", // iOS name of VeryLow
                BugseeOptions.DetectMemoryLeaksMode to "DEEP_DEBUG_ONLY", // Android constant
            )
        )

        assertEquals(BugseeSeverity.VeryLow, options.reportingDefaultBugPriority)
        assertEquals(BugseeMemoryLeakMode.DeepDebugOnly, options.detectMemoryLeaksMode)
    }

    @Test
    fun `crash handler type is sent to iOS only as the native Int value`() {
        val options = BugseeLaunchOptions()
        options.captureCrashHandlerType = BugseeCrashHandlerType.BSD

        val map = options.toMap()

        assertEquals(BugseeCrashHandlerType.BSD, options.captureCrashHandlerType)
        if (isAndroid) {
            assertFalse(BugseeOptions.CaptureCrashHandlerType in map)
        } else {
            assertEquals(1, map[BugseeOptions.CaptureCrashHandlerType])
        }
    }

    @Test
    fun `crash handler type accepts the native Int values and constant names`() {
        assertEquals(
            BugseeCrashHandlerType.Mach,
            BugseeLaunchOptions(mapOf(BugseeOptions.CaptureCrashHandlerType to 2)).captureCrashHandlerType,
        )
        assertEquals(
            BugseeCrashHandlerType.BSD,
            BugseeLaunchOptions(mapOf(BugseeOptions.CaptureCrashHandlerType to "BSD")).captureCrashHandlerType,
        )
        // 0 is not a value of the iOS enum: rejected, the previous value stays
        val options = BugseeLaunchOptions()
        options.captureCrashHandlerType = BugseeCrashHandlerType.BSD
        options.setCustomOption(BugseeOptions.CaptureCrashHandlerType, 0)
        assertEquals(BugseeCrashHandlerType.BSD, options.captureCrashHandlerType)
    }

    @Test
    fun `crash signals default to the SDK choice and combine with or`() {
        val options = BugseeLaunchOptions()
        assertEquals(BugseeCrashSignals.Default, options.captureCrashSignals)
        assertEquals(BugseeCrashSignals.Default, options.toMap()[BugseeOptions.CaptureCrashSignals])
        assertEquals(BugseeCrashSignals.Default, BugseeOptionsSpec.defaults(isAndroid = false)[BugseeOptions.CaptureCrashSignals])
        // Android SDK 7.5 has the option too (NdkOptions.CrashSignals), with the same bit values.
        assertEquals(BugseeCrashSignals.Default, BugseeOptionsSpec.defaults(isAndroid = true)[BugseeOptions.CaptureCrashSignals])

        options.captureCrashSignals = BugseeCrashSignals.ABRT or BugseeCrashSignals.ILL or BugseeCrashSignals.TRAP

        assertEquals(41, options.captureCrashSignals)
        assertEquals(41, options.toMap()[BugseeOptions.CaptureCrashSignals])
    }

    @Test
    fun `crash signal bits match the iOS SDK`() {
        assertEquals(0, BugseeCrashSignals.None)
        assertEquals(listOf(1, 2, 4, 8, 16, 32), with(BugseeCrashSignals) { listOf(ABRT, SEGV, BUS, ILL, FPE, TRAP) })
        assertEquals(63, BugseeCrashSignals.All)
        assertEquals(128, BugseeCrashSignals.Default)
    }

    @Test
    fun `removed iOS options are passed through as custom options`() {
        val options = BugseeLaunchOptions(
            mapOf(
                "com.bugsee.option.capture.mach-exceptions" to false,
                "com.bugsee.option.detect.kill" to true,
            )
        )

        val map = options.toMap()

        // Not translated: they reach the native SDK as unknown keys, which iOS SDK 7 ignores
        assertEquals(false, map["com.bugsee.option.capture.mach-exceptions"])
        assertEquals(true, map["com.bugsee.option.detect.kill"])
        assertEquals(BugseeCrashHandlerType.MachAndBSD, options.captureCrashHandlerType)
    }

    @Test
    fun `an enum value the platform does not support is rejected`() {
        val options = BugseeLaunchOptions()
        options.captureVideoFrameRate = BugseeFrameRate.Raw // Android only

        if (isAndroid) {
            assertEquals(BugseeFrameRate.Raw, options.captureVideoFrameRate)
            assertEquals("Raw", options.toMap()[BugseeOptions.CaptureVideoFrameRate])
        } else {
            assertEquals(BugseeFrameRate.High, options.captureVideoFrameRate)
            assertEquals(3, options.toMap()[BugseeOptions.CaptureVideoFrameRate])
        }
    }

    @Test
    fun `native toMap output builds the same options`() {
        val original = BugseeLaunchOptions().apply {
            captureVideoFrameRate = BugseeFrameRate.Medium
            reportingDefaultCrashPriority = BugseeSeverity.Critical
            captureLogsLevel = BugseeLogLevel.Warning
            duration = 90
        }

        val copy = BugseeLaunchOptions(original.toMap())

        assertEquals(BugseeFrameRate.Medium, copy.captureVideoFrameRate)
        assertEquals(BugseeSeverity.Critical, copy.reportingDefaultCrashPriority)
        assertEquals(BugseeLogLevel.Warning, copy.captureLogsLevel)
        assertEquals(90, copy.duration)
        assertEquals(original.toMap(), copy.toMap())
    }

    // --- spec ---

    @Test
    fun `spec covers both platforms`() {
        assertTrue(BugseeOptionsSpec.knownKeys(isAndroid = true).all { it in BugseeOptionsSpec.allKeys })
        assertTrue(BugseeOptionsSpec.knownKeys(isAndroid = false).all { it in BugseeOptionsSpec.allKeys })
        assertEquals(
            BugseeOptionsSpec.allKeys,
            BugseeOptionsSpec.knownKeys(isAndroid = true) + BugseeOptionsSpec.knownKeys(isAndroid = false)
        )
        assertTrue(BugseeOptionsSpec.manifestEnumEntries.isNotEmpty())
    }

    private companion object {
        const val ANDROID_WRAPPER_KEY = "com.bugsee.option.\$\$WRAPPER"
    }
}
