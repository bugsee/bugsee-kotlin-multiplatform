@file:OptIn(ExperimentalNativeApi::class)

package com.bugsee.kmp.nsexception

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.getStackTraceAddresses
import platform.Foundation.NSException
import platform.Foundation.NSNumber

public class BugseeNSException private constructor(
    name: String,
    reason: String?,
    private val stackFrameAddresses: List<NSNumber>,
    private val stackFrameSymbols: List<String>,
) : NSException(name, reason, null) {
    public constructor(throwable: Throwable) : this(throwable, throwable.reportedFrames())

    private constructor(throwable: Throwable, frames: Frames) : this(
        name = throwable.name,
        reason = throwable.reasonWithCauses(),
        stackFrameAddresses = frames.addresses.map { address -> NSNumber(unsignedLongLong = address.toULong()) },
        stackFrameSymbols = frames.symbols,
    )

    override fun callStackReturnAddresses(): List<*> = stackFrameAddresses

    override fun callStackSymbols(): List<*> = stackFrameSymbols
}

private class Frames(val symbols: List<String>, val addresses: List<Long>)

/**
 * The frames of this throwable without its constructors. Kotlin/Native captures the stack in
 * `Throwable`'s constructor, so in a binary with Kotlin symbols the stack starts with the
 * constructors of `Throwable` (absent when a cause is passed), of the superclasses and of the
 * throwable's own class. The JVM leaves those frames out, and the iOS SDK titles a `logException`
 * report "<name> at <first frame>", so they are dropped here: the stack starts where the throwable
 * is created. The symbols and the addresses are dropped alike, as the SDK pairs them by index; if
 * their counts differ, nothing is dropped.
 */
private fun Throwable.reportedFrames(): Frames {
    val symbols = getStackTrace().toList()
    val addresses = getStackTraceAddresses()
    if (symbols.size != addresses.size) return Frames(symbols, addresses)
    val count = constructorFrameCount(symbols, this::class.qualifiedName)
    return Frames(symbols.drop(count), addresses.drop(count))
}

/**
 * The number of leading [frames] that are a throwable's constructors: those of `Throwable` and its
 * superclasses, then its own class's.
 *
 * For a class with a name ([qualifiedClassName]), up to the last leading constructor frame that
 * names it: `<class>#<init>…`, or `<class>.<init>#…` for a private constructor. A constructor frame
 * after it, such as `Holder#<init>` for a throwable created in `Holder`'s constructor, is where it
 * was created and is kept; a throwable created in a constructor of its own class loses that frame.
 * An anonymous or local class has no qualified name: up to the first leading frame in the form
 * `<class>.<init>#…`, which is its own unless a superclass's constructor is private. `0` when no
 * frame matches, for example in a binary without Kotlin symbols.
 */
internal fun constructorFrameCount(frames: List<String>, qualifiedClassName: String?): Int {
    val leading = frames.takeWhile(::isConstructorFrame)
    val own = if (qualifiedClassName != null) {
        val ownFrames = listOf("kfun:$qualifiedClassName#<init>", "kfun:$qualifiedClassName.<init>#")
        leading.indexOfLast { frame -> ownFrames.any { it in frame } }
    } else {
        leading.indexOfFirst { ".<init>#" in it }
    }
    return own + 1
}

// "kfun:kotlin.Exception#<init>(kotlin.String?){}"; for a private constructor
// "kfun:com.example.FooException.<init>#internal", and for an anonymous or local class
// "kfun:com.example.Foo.Foo$bar$1.<init>#internal".
private fun isConstructorFrame(frame: String): Boolean = "#<init>" in frame || ".<init>#" in frame

private val Throwable.name: String
    get() = "KmpManagedException: " + (this::class.qualifiedName ?: this::class.simpleName ?: "Throwable")

// Causes listed after the message, at most this many.
private const val MAX_CAUSES = 10

/**
 * The message, then a "Caused by: <cause>" line for each cause, as Kotlin's `stackTraceToString`
 * prints them. An NSException has no cause, and the iOS SDK reports only its name, reason and
 * frames, so the causes go into the reason; the frames stay those of this throwable.
 *
 * `message` and `cause` can be overridden and throw. The crash hook builds its report here, so a
 * failing one is left out rather than losing the report.
 */
private fun Throwable.reasonWithCauses(): String? {
    val lines = mutableListOf<String>()
    runCatching { message }.getOrNull()?.let { lines += it }

    val seen = mutableListOf<Throwable>(this)
    var next = runCatching { cause }.getOrNull()
    while (next != null && seen.none { it === next } && seen.size <= MAX_CAUSES) {
        val current: Throwable = next
        lines += "Caused by: ${current.describe()}"
        seen += current
        next = runCatching { current.cause }.getOrNull()
    }

    return if (lines.isEmpty()) null else lines.joinToString("\n")
}

// toString of an app's exception can throw; the report is built in the crash hook, so a failing
// toString is replaced by the class name.
private fun Throwable.describe(): String =
    runCatching { toString() }.getOrElse { this::class.qualifiedName ?: this::class.simpleName ?: "Throwable" }
