package com.bugsee.kmp

/**
 * Value type of a launch option, used to accept only values the native SDKs can read.
 * [BugseeOptionsSpec.types] assigns one to every option key.
 */
internal sealed class BugseeOptionType {
    /** Returns [value] converted to this type, or `null` when it cannot be. */
    abstract fun coerce(value: Any, isAndroid: Boolean): Any?

    /** The form the native SDK of the platform expects. */
    open fun toNative(value: Any, isAndroid: Boolean): Any = value

    object BooleanType : BugseeOptionType() {
        override fun coerce(value: Any, isAndroid: Boolean): Any? = value as? Boolean
    }

    object IntType : BugseeOptionType() {
        override fun coerce(value: Any, isAndroid: Boolean): Any? = (value as? Number)?.toIntInRangeOrNull()
    }

    object FloatType : BugseeOptionType() {
        override fun coerce(value: Any, isAndroid: Boolean): Any? = (value as? Number)?.toFiniteFloatOrNull()
    }

    object StringType : BugseeOptionType() {
        override fun coerce(value: Any, isAndroid: Boolean): Any? = value as? String
    }

    /**
     * An enum option. Accepts a KMP entry, a name ([names], lower-cased: KMP entry names and the
     * native constant names of both SDKs) or a native Int value ([values]).
     *
     * [android] and [ios] map the entries a platform's SDK accepts to the native value it expects
     * (Android: constant name, iOS: Int); `null` when the platform has no such option. An entry
     * the current platform does not accept is rejected.
     */
    class EnumType(
        private val names: Map<String, Enum<*>>,
        private val values: Map<Int, Enum<*>>,
        private val android: Map<Enum<*>, Any>?,
        private val ios: Map<Enum<*>, Any>?,
    ) : BugseeOptionType() {
        override fun coerce(value: Any, isAndroid: Boolean): Any? {
            val entry = when (value) {
                is Enum<*> -> value.takeIf { it in names.values }
                is String -> names[value.lowercase()]
                is Number -> value.toWholeIntOrNull()?.let { values[it] }
                else -> null
            } ?: return null

            val accepted = if (isAndroid) android else ios
            return entry.takeIf { accepted == null || it in accepted }
        }

        override fun toNative(value: Any, isAndroid: Boolean): Any =
            (if (isAndroid) android else ios)?.get(value) ?: (value as Enum<*>).name
    }
}

/**
 * This number as an Int, or `null` when it is NaN, infinite or outside the Int range. A fraction is
 * dropped. The Android SDK's option parser does the same for a Long, a Float and a Double, and
 * converts other numbers unchecked.
 */
internal fun Number.toIntInRangeOrNull(): Int? = when (this) {
    is Byte, is Short, is Int -> toInt()
    is Long -> if (this >= Int.MIN_VALUE && this <= Int.MAX_VALUE) toInt() else null
    else -> toDouble().let { if (it.isFinite() && it >= Int.MIN_VALUE && it <= Int.MAX_VALUE) it.toInt() else null }
}

/** This number as an Int when it is a whole number in the Int range, else `null`: an enum's native value. */
internal fun Number.toWholeIntOrNull(): Int? = toIntInRangeOrNull()?.takeIf { it.toDouble() == toDouble() }

/**
 * This number as a Float, or `null` when it is NaN, infinite or outside the Float range, as the
 * Android SDK's option parser does for a Double. Both SDKs take a Float NaN as it is, and a NaN
 * performance sample rate never samples.
 */
internal fun Number.toFiniteFloatOrNull(): Float? =
    toDouble().let { if (it.isFinite() && it >= -Float.MAX_VALUE && it <= Float.MAX_VALUE) it.toFloat() else null }
