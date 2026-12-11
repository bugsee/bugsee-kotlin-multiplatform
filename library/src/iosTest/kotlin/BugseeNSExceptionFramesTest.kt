package com.bugsee.kmp.nsexception

import platform.Foundation.NSNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Kotlin/Native captures a throwable's stack in `Throwable`'s constructor, so it starts with the
 * constructors; the iOS SDK titles a `logException` report with the first frame (#71).
 */
class BugseeNSExceptionFramesTest {

    class SubclassException(message: String) : IllegalStateException(message)

    class SecondaryConstructorException(message: String) : RuntimeException(message) {
        constructor(code: Int) : this("code $code")
    }

    class PrivateConstructorException private constructor(message: String) : RuntimeException(message) {
        companion object {
            fun create() = PrivateConstructorException("private")
        }
    }

    internal class InternalException(message: String) : RuntimeException(message)

    class Holder {
        val exception = IllegalArgumentException("in holder")
    }

    private fun firstSymbol(throwable: Throwable): String =
        BugseeNSException(throwable).callStackSymbols().first() as String

    private fun assertFirstFrame(expected: String, throwable: Throwable) {
        val symbol = firstSymbol(throwable)
        assertTrue(expected in symbol, symbol)
    }

    private fun createStdlib(): Throwable = IllegalStateException("stdlib")
    private fun createSubclass(): Throwable = SubclassException("subclass")
    private fun createSecondary(): Throwable = SecondaryConstructorException(1)
    private fun createInternal(): Throwable = InternalException("internal")
    private fun createAnonymous(): Throwable = object : RuntimeException("anonymous") {}
    private fun createLocal(): Throwable {
        class LocalException : RuntimeException("local")
        return LocalException()
    }

    @Test
    fun `the first frame is where the throwable is created`() {
        assertFirstFrame("createStdlib", createStdlib())
        assertFirstFrame("createSubclass", createSubclass())
        assertFirstFrame("createSecondary", createSecondary())
        assertFirstFrame("createInternal", createInternal())
        assertFirstFrame("PrivateConstructorException.Companion#create", PrivateConstructorException.create())
        assertFirstFrame("createAnonymous", createAnonymous())
        assertFirstFrame("createLocal", createLocal())
    }

    @Test
    fun `a throwable created in another constructor keeps that constructor's frame`() {
        assertFirstFrame("Holder#<init>", Holder().exception)
    }

    // The SDK pairs a symbol with the address at the same index.
    @Test
    fun `the addresses are dropped alike`() {
        val throwable = createSubclass()
        val exception = BugseeNSException(throwable)
        val symbols = exception.callStackSymbols()
        val addresses = exception.callStackReturnAddresses().map { (it as NSNumber).unsignedLongLongValue.toLong() }

        assertTrue(symbols.size < throwable.getStackTrace().size)
        assertEquals(throwable.getStackTrace().toList().takeLast(symbols.size), symbols)
        assertEquals(throwable.getStackTraceAddresses().takeLast(symbols.size), addresses)
    }

    // Synthetic frames, so the rule does not depend on what a Kotlin/Native version captures.
    private fun frame(symbol: String) = "0   app   0x0000000100004000 $symbol + 16"

    @Test
    fun `the own class's last constructor frame ends the drop`() {
        val frames = listOf(
            frame("kfun:kotlin.Throwable#<init>(kotlin.String?){}"),
            frame("kfun:com.example.FooException#<init>(kotlin.String){}"),
            frame("kfun:com.example.FooException#<init>(kotlin.Int){}"),
            frame("kfun:com.example.Holder#<init>(){}"),
            frame("kfun:com.example#main(){}"),
        )

        assertEquals(3, constructorFrameCount(frames, "com.example.FooException"))
    }

    @Test
    fun `a class whose name is a prefix of another's is not matched`() {
        val frames = listOf(
            frame("kfun:kotlin.Throwable#<init>(kotlin.String?){}"),
            frame("kfun:com.example.FooException#<init>(kotlin.String){}"),
            frame("kfun:com.example.FooExceptionHolder#<init>(){}"),
            frame("kfun:com.example#main(){}"),
        )

        assertEquals(2, constructorFrameCount(frames, "com.example.FooException"))
        assertEquals(0, constructorFrameCount(frames, "com.example.Foo"))
    }

    @Test
    fun `a private constructor frame is matched`() {
        val frames = listOf(
            frame("kfun:kotlin.Throwable#<init>(kotlin.String?){}"),
            frame("kfun:com.example.FooException.<init>#internal"),
            frame("kfun:com.example.FooException.Companion#create(){}"),
        )

        assertEquals(2, constructorFrameCount(frames, "com.example.FooException"))
    }

    @Test
    fun `an anonymous class ends the drop at its constructor frame`() {
        val frames = listOf(
            frame("kfun:kotlin.Throwable#<init>(kotlin.String?){}"),
            frame("kfun:kotlin.RuntimeException#<init>(kotlin.String?){}"),
            frame("kfun:com.example.Foo.Foo\$bar\$1.<init>#internal"),
            frame("kfun:com.example.Holder#<init>(){}"),
            frame("kfun:com.example.Foo#bar(){}"),
        )

        assertEquals(3, constructorFrameCount(frames, null))
    }

    @Test
    fun `nothing is dropped without Kotlin symbols`() {
        val frames = listOf(
            "0   MyApp   0x0000000100004000 MyApp + 16384",
            "1   MyApp   0x0000000100004100 MyApp + 16640",
        )

        assertEquals(0, constructorFrameCount(frames, "kotlin.IllegalStateException"))
        assertEquals(0, constructorFrameCount(frames, null))
    }
}
