package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Global attributes of each type set through KMP, read back from the iOS SDK (#76). */
class AttributesNativeIosTest {
    private val bugsee = BugseeInternal()
    private val names = mutableListOf<String>()

    @AfterTest
    fun clear() {
        names.forEach(bugsee::clearAttribute)
    }

    private fun roundTrip(value: Any): Any? {
        val name = "kmp76_${names.size}"
        names += name
        bugsee.setAttribute(name, value)
        return bugsee.getAttribute(name)
    }

    @Test
    fun `strings and numbers come back with their type`() {
        assertEquals("text", roundTrip("text"))
        assertEquals(42, roundTrip(42))
        assertEquals(5_000_000_000L, roundTrip(5_000_000_000L))
        assertEquals(1.5, roundTrip(1.5))
        assertEquals(2.5f, roundTrip(2.5f))
    }

    // As the KDoc of setAttribute says.
    @Test
    fun `small and unsigned integers come back widened`() {
        assertEquals(7, roundTrip(7.toByte()))
        assertEquals(300, roundTrip(300.toShort()))
        assertEquals(200, roundTrip(200.toUByte()))
        assertEquals(60_000, roundTrip(60_000.toUShort()))
        assertEquals(4_000_000_000L, roundTrip(4_000_000_000u))
        assertEquals(Long.MAX_VALUE, roundTrip(Long.MAX_VALUE.toULong()))
    }

    @Test
    fun `a ULong above Long MAX_VALUE is not set`() {
        assertNull(roundTrip(Long.MAX_VALUE.toULong() + 1u))
    }

    // As the KDoc of setAttribute says.
    @Test
    fun `a Boolean comes back as a Byte`() {
        assertEquals(1.toByte(), roundTrip(true))
        assertEquals(0.toByte(), roundTrip(false))
    }

    // The attribute keeps the value it had: a value that is not set changes nothing.
    @Test
    fun `a map is not set`() {
        assertEquals("before", roundTrip("before"))
        bugsee.setAttribute(names.single(), mapOf("k" to 1))

        assertEquals("before", bugsee.getAttribute(names.single()))
    }

    @Test
    fun `clearAllAttributes clears every attribute`() {
        roundTrip("one")
        roundTrip(2)
        bugsee.clearAllAttributes()

        names.forEach { assertNull(bugsee.getAttribute(it), it) }
    }

    @Test
    fun `a cleared attribute reads as null`() {
        roundTrip("text")
        bugsee.clearAttribute(names.single())

        assertNull(bugsee.getAttribute(names.single()))
    }
}
