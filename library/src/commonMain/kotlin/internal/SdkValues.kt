package com.bugsee.kmp.internal

import com.bugsee.kmp.toFiniteFloatOrNull
import kotlin.time.Instant

/*
 * The values the wrapper hands to the native SDKs, under one rule on both platforms. Each SDK keeps
 * only some types and drops or changes the others without telling the app, and the two SDKs differ.
 *
 * A scalar is a String, a Boolean or a number: Byte, Short, Int, Long, Float or Double, or an
 * unsigned number that fits in a Long. Byte, Short, UByte and UShort are passed as Int, UInt and
 * ULong as Long: the Android SDK keeps an Int attribute but drops a Byte or a Short.
 *
 * A Float or a Double is a scalar only when it is finite: JSON has no NaN or infinity, and the SDKs
 * write them differently. Given a NaN or infinite launch option, iOS SDK 7.2.0 sends the session
 * request without a body (BGSJSONUtils.m returns nil), and the session is not initialized ("Session
 * not initialized. - Body cannot be empty", seen on the simulator); in a report or a trace it writes
 * them as null (BGSJSONWriter.m:204-207). Android SDK 7.7.0 writes them as the strings "NaN",
 * "Infinity" and "-Infinity" (Writer.java, writeFloatingPoint). So a NaN or infinite trace value,
 * event param or report attribute is passed as that text.
 *
 * Global attributes and custom launch options take scalars only: the Android SDK stores nothing
 * else as an attribute. Trace values, event params and report attributes take any value: arrays,
 * collections and maps of values, at any depth, with null elements; any other value, and a map key
 * that is not a String, is passed as its toString(). Arrays and collections are passed as lists: the
 * iOS SDK writes a Kotlin array as text, and the Android SDK drops a collection that is not
 * Serializable. They are copied, so the SDK never holds the app's collection: the SDKs
 * write values later on their own threads, and Kotlin/Native would hand the iOS SDK the app's
 * collection itself.
 *
 * A global attribute that is a Double must also fit a Float: Android SDK 7.7.0 saves a Double
 * attribute as a Float (BugseeAttributes.java:174-180), and reports read the saved attributes
 * (toMap(), :214-217), as does getAttribute after a restart. It drops one of Float.MAX_VALUE or more
 * without a word, saves one below -Float.MAX_VALUE as -Float.MAX_VALUE or -Infinity, and one too
 * close to 0 as 0 (1e39, -1e39 and 1e-50 seen on the emulator).
 *
 * A date, a kotlin.time.Instant or a date of the platform, is passed as an ISO 8601 string in UTC,
 * as Instant writes itself: the iOS SDK would write an NSDate as seconds since 1970 and an Instant as
 * null in a report attribute, the Android SDK a Date as its toString() in the device time zone.
 *
 * The copy is made on the caller's thread. Like any other read of the collection, it must not run
 * while another thread changes the collection: the copy would throw to the caller.
 */

private const val TAG = "BugseeValues"

/**
 * The value of a global attribute; `null`, logged, when [value] is not a scalar or is a Double that
 * does not fit a Float.
 */
internal fun attributeValue(name: String, value: Any): Any? {
    val scalar = sdkScalar(value)
    val problem = when {
        scalar == null -> notScalar(value)
        scalar is Double && !scalar.fitsFloat() ->
            "$scalar does not fit a Float (the Android SDK stores a Double attribute as a Float)"
        else -> return scalar
    }
    Logger.e(TAG, "setAttribute: ignoring '$name': $problem")
    return null
}

/**
 * Whether this Double can be stored as a Float: within the Float range, below Float.MAX_VALUE, which
 * the Android SDK does not store, and not so close to 0 that it would become 0.
 */
private fun Double.fitsFloat(): Boolean = toFiniteFloatOrNull() != null && this < Float.MAX_VALUE

/** The value of a custom launch option; `null`, logged, when [value] is not a scalar. */
internal fun customOptionValue(key: String, value: Any): Any? =
    sdkScalar(value) ?: null.also { Logger.e(TAG, "Ignoring launch option $key: ${notScalar(value)}") }

/**
 * A trace value or a report attribute. A value of another type, or a map key that is not a String,
 * is replaced by its `toString()`, taken here, on the caller's thread: the iOS SDK would write its
 * description, which for a Kotlin object is `toString()`, on its own thread every time it writes a
 * trace value, and null in a report; the Android SDK would drop an object that is not `Serializable`.
 */
internal fun sdkValue(value: Any): Any = convert(value, keepOthers = false)

/** Event params, converted as [sdkValue] converts each value. */
@Suppress("UNCHECKED_CAST")
internal fun eventParams(params: Map<String, Any>): LinkedHashMap<String, Any?> =
    convert(params, keepOthers = false) as LinkedHashMap<String, Any?>

/** A copy of [value]'s collections, with any other value kept as it is: for the iOS network headers. */
internal fun copiedValue(value: Any): Any = convert(value, keepOthers = true)

/**
 * A value of a platform type in trace values, event params and report attributes: a date as
 * [isoDate], or a value the SDK writes well, kept as it is. `null` for any other value.
 */
internal expect fun platformValue(value: Any): Any?

/** A date as an ISO 8601 string in UTC, such as `2026-01-31T09:30:00.250Z`, as kotlin.time.Instant writes it. */
internal fun isoDate(epochMilliseconds: Long): String = Instant.fromEpochMilliseconds(epochMilliseconds).toString()

/**
 * [value] with its arrays and collections copied as lists, its maps copied, and dates as ISO strings.
 * Any other value, and a map key that is not a String, is kept as it is when [keepOthers] is true and
 * replaced by its `toString()` otherwise.
 */
private fun convert(value: Any, keepOthers: Boolean): Any {
    sdkScalar(value)?.let { return it }
    if (value is Instant) return value.toString()
    platformValue(value)?.let { return it }
    elements(value)?.let { items ->
        return items.mapTo(ArrayList(items.size)) { item -> item?.let { convert(it, keepOthers) } }
    }
    if (value is Map<*, *>) {
        val result = LinkedHashMap<Any?, Any?>(value.size)
        for ((key, item) in value) {
            val convertedKey = if (key is String || keepOthers) key else key?.let(::describe) ?: "null"
            result[convertedKey] = item?.let { convert(it, keepOthers) }
        }
        return result
    }
    return if (keepOthers) value else describe(value)
}

/** The elements of an array or a collection, which is passed as a list; `null` for any other value. */
@OptIn(ExperimentalUnsignedTypes::class)
private fun elements(value: Any): Collection<*>? = when (value) {
    is Collection<*> -> value
    is Array<*> -> value.asList()
    is ByteArray -> value.asList()
    is ShortArray -> value.asList()
    is IntArray -> value.asList()
    is LongArray -> value.asList()
    is FloatArray -> value.asList()
    is DoubleArray -> value.asList()
    is BooleanArray -> value.asList()
    is CharArray -> value.asList()
    is UByteArray -> value.asList()
    is UShortArray -> value.asList()
    is UIntArray -> value.asList()
    is ULongArray -> value.asList()
    else -> null
}

private fun sdkScalar(value: Any): Any? = when (value) {
    is String, is Boolean, is Int, is Long -> value
    is Float -> value.takeIf { it.isFinite() }
    is Double -> value.takeIf { it.isFinite() }
    is Byte -> value.toInt()
    is Short -> value.toInt()
    is UByte -> value.toInt()
    is UShort -> value.toInt()
    is UInt -> value.toLong()
    is ULong -> if (value <= Long.MAX_VALUE.toULong()) value.toLong() else null
    else -> null
}

/** Why [value] is not a scalar, for the log. */
private fun notScalar(value: Any): String = when (value) {
    is Float, is Double -> "$value is not a finite number"
    is ULong -> "$value is above Long.MAX_VALUE"
    else -> "a value of type ${typeName(value)} is not a String, Boolean or number"
}

private fun describe(value: Any): String =
    try {
        value.toString()
    } catch (e: Throwable) {
        Logger.e(TAG, "toString() of a ${typeName(value)} threw; its class name is recorded instead", e)
        typeName(value)
    }

// The class of a list or map from listOf / mapOf has no simple name on Kotlin/Native.
private fun typeName(value: Any): String = when (value) {
    is List<*> -> "List"
    is Set<*> -> "Set"
    is Collection<*> -> "Collection"
    is Map<*, *> -> "Map"
    else -> value::class.simpleName ?: "(anonymous)"
}
