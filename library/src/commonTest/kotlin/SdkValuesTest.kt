package com.bugsee.kmp.internal

import kotlin.math.nextDown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Instant

/** One rule on both platforms for the values the wrapper hands to the SDKs (#54). */
class SdkValuesTest {

    @Test
    fun `a global attribute or a custom option takes strings booleans and numbers`() {
        assertEquals("text", attributeValue("a", "text"))
        assertEquals(true, attributeValue("a", true))
        assertEquals(42, attributeValue("a", 42))
        assertEquals(42L, attributeValue("a", 42L))
        assertEquals(1.5f, attributeValue("a", 1.5f))
        assertEquals(2.5, attributeValue("a", 2.5))
        assertEquals("text", customOptionValue("a", "text"))
        assertEquals(42, customOptionValue("a", 42))
    }

    @Test
    fun `small and unsigned numbers are passed as Int or Long`() {
        assertEquals(3, attributeValue("a", 3.toByte()))
        assertEquals(3, attributeValue("a", 3.toShort()))
        assertEquals(3, attributeValue("a", 3.toUByte()))
        assertEquals(3, attributeValue("a", 3.toUShort()))
        assertEquals(3L, attributeValue("a", 3u))
        assertEquals(3L, attributeValue("a", 3uL))
        assertNull(attributeValue("a", ULong.MAX_VALUE))
    }

    @Test
    fun `a global attribute or a custom option of another type is dropped`() {
        val values = listOf<Any>(listOf("a"), setOf("a"), mapOf("a" to 1), Plan.Pro, Cart(mutableListOf()), byteArrayOf(1), 'A', Any())
        for (value in values) {
            assertNull(attributeValue("a", value), "attribute $value")
            assertNull(customOptionValue("a", value), "custom option $value")
        }
    }

    @Test
    fun `a global attribute or a custom option that is NaN or infinite is dropped`() {
        val values = listOf<Any>(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (value in values) {
            assertNull(attributeValue("a", value), "attribute $value")
            assertNull(customOptionValue("a", value), "custom option $value")
        }
        assertEquals(Double.MAX_VALUE, customOptionValue("a", Double.MAX_VALUE))
        assertEquals(-Float.MAX_VALUE, attributeValue("a", -Float.MAX_VALUE))
    }

    @Test
    fun `a global attribute that is a Double that does not fit a Float is dropped`() {
        val values = listOf(
            1e39,
            -1e39,
            Double.MAX_VALUE,
            -Double.MAX_VALUE,
            Float.MAX_VALUE.toDouble(), // the Android SDK drops Float.MAX_VALUE and more
            (-Float.MAX_VALUE.toDouble()).nextDown(),
            1e-50,
            -1e-50,
            Double.MIN_VALUE,
            Float.MIN_VALUE.toDouble() / 2, // becomes 0f
        )
        for (value in values) {
            assertNull(attributeValue("a", value), "attribute $value")
        }
    }

    @Test
    fun `a global attribute that is a Double that fits a Float is kept`() {
        val values = listOf(
            0.0,
            1.5,
            0.1,
            3.4e38,
            Float.MAX_VALUE.toDouble().nextDown(),
            -Float.MAX_VALUE.toDouble(),
            Float.MIN_VALUE.toDouble(),
            -Float.MIN_VALUE.toDouble(),
            1e-45, // becomes Float.MIN_VALUE
        )
        for (value in values) {
            assertEquals(value, attributeValue("a", value), "attribute $value")
        }
        assertEquals(-0.0, attributeValue("a", -0.0))
    }

    @Test
    fun `the Float range applies to global attributes only`() {
        assertEquals(1e39, customOptionValue("a", 1e39))
        assertEquals(1e39, sdkValue(1e39))
        assertEquals(listOf(1e-50), sdkValue(listOf(1e-50)))
        assertEquals(linkedMapOf<String, Any?>("big" to 1e39), eventParams(mapOf("big" to 1e39)))
    }

    @Test
    fun `NaN and infinity in a trace value or event params become their text`() {
        assertEquals("NaN", sdkValue(Double.NaN))
        assertEquals("Infinity", sdkValue(Float.POSITIVE_INFINITY))
        assertEquals(listOf("-Infinity", 1.5, "NaN"), sdkValue(doubleArrayOf(Double.NEGATIVE_INFINITY, 1.5, Double.NaN)))
        assertEquals(linkedMapOf<String, Any?>("nan" to "NaN", "ok" to 2.5f), eventParams(mapOf("nan" to Float.NaN, "ok" to 2.5f)))
    }

    @Test
    fun `a trace value keeps collections as copies and a set as a list`() {
        val numbers = mutableListOf(1, 2)
        val names = linkedSetOf("a", "b")
        val map = mutableMapOf<String, Any>("numbers" to numbers, "names" to names)
        val list = mutableListOf<Any?>(map, "text", null)

        val copy = sdkValue(list)
        numbers += 3
        names += "c"
        map["added"] = "x"
        list += "added"

        assertEquals(listOf(mapOf("numbers" to listOf(1, 2), "names" to listOf("a", "b")), "text", null), copy)
    }

    @Test
    @OptIn(ExperimentalUnsignedTypes::class)
    fun `arrays and other collections are passed as lists and copied`() {
        val bytes = byteArrayOf(1, 2)
        val strings = arrayOf("a", null)

        val copy = sdkValue(
            mapOf(
                "bytes" to bytes,
                "ints" to intArrayOf(10, 20),
                "strings" to strings,
                "flags" to booleanArrayOf(true),
                "chars" to charArrayOf('x'),
                "unsigned" to ubyteArrayOf(200u),
                "values" to mapOf("k" to 1).values,
            ),
        )
        bytes[0] = 9
        strings[0] = "changed"

        assertEquals(
            mapOf(
                "bytes" to listOf(1, 2),
                "ints" to listOf(10, 20),
                "strings" to listOf("a", null),
                "flags" to listOf(true),
                "chars" to listOf("x"),
                "unsigned" to listOf(200),
                "values" to listOf(1),
            ),
            copy,
        )
    }

    @Test
    fun `a date is an ISO 8601 string in UTC as an Instant is`() {
        assertEquals("1970-01-01T00:00:00Z", isoDate(0))
        assertEquals("2001-01-01T00:00:00.250Z", isoDate(978_307_200_250))
        assertEquals(isoDate(978_307_200_250), sdkValue(Instant.fromEpochMilliseconds(978_307_200_250)))
    }

    @Test
    fun `another type and a map key that is not a string become their text`() {
        val cart = Cart(mutableListOf("apple"))

        val copy = sdkValue(mapOf("cart" to cart, "plan" to Plan.Pro, "grade" to 'A', "codes" to mapOf(1 to "one", null to "none")))
        cart.items += "pear"

        assertEquals(mapOf("cart" to "Cart(items=[apple])", "plan" to "Pro", "grade" to "A", "codes" to mapOf("1" to "one", "null" to "none")), copy)
    }

    @Test
    fun `a toString that throws is replaced by the class name`() {
        assertEquals(listOf("ToStringThrows"), sdkValue(listOf(ToStringThrows())))
    }

    @Test
    fun `event params keep their order`() {
        val params = linkedMapOf<String, Any>("z" to 1, "a" to 2, "m" to 3)

        assertEquals(listOf("z", "a", "m"), eventParams(params).keys.toList())
    }

    @Test
    fun `copied headers keep other values as they are`() {
        val other = Any()
        val cookies = mutableListOf("a=1")

        val copy = copiedValue(mapOf("Set-Cookie" to cookies, "X-Other" to other)) as Map<*, *>
        cookies += "b=2"

        assertEquals(listOf("a=1"), copy["Set-Cookie"])
        assertSame(other, copy["X-Other"])
    }

    private enum class Plan { Pro }

    private data class Cart(val items: MutableList<String>)

    private class ToStringThrows {
        override fun toString(): String = throw IllegalStateException("toString")
    }
}
