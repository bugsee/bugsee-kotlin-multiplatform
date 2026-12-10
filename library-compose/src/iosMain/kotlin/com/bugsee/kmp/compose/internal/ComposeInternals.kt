@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.bugsee.kmp.compose.internal

import androidx.compose.ui.node.LayoutNode
import androidx.compose.ui.node.requireOwner
import androidx.compose.ui.semantics.SemanticsConfiguration

/**
 * The only place that touches compose-ui `internal` declarations; everything else works on `Any`
 * and the public `LayoutInfo`. On a Compose Multiplatform version whose internals differ from the
 * one this library was compiled against (compose-multiplatform-libraries in the version catalog),
 * any of these can throw `IrLinkageError` at run time: klib partial linkage links the app and
 * fails the call. ComposeViewHierarchy then falls back to the markers-only tree.
 * scripts/test-compose-versions.sh checks newer versions.
 */
internal object ComposeInternals : ComposeTreeAccess {
    override fun rootOf(marker: BugseeTagNode): Any = marker.requireOwner().root

    override fun children(layoutNode: Any): List<Any> = (layoutNode as LayoutNode).children

    override fun measurePolicy(layoutNode: Any): Any = (layoutNode as LayoutNode).measurePolicy

    override fun semantics(layoutNode: Any): SemanticsConfiguration? =
        (layoutNode as LayoutNode).semanticsConfiguration
}

/** What the LayoutNode walk needs from compose-ui. Tests substitute a failing one. */
internal interface ComposeTreeAccess {
    /** The root LayoutNode of the composition [marker] is attached to. */
    fun rootOf(marker: BugseeTagNode): Any

    fun children(layoutNode: Any): List<Any>

    fun measurePolicy(layoutNode: Any): Any

    /** The node's own (unmerged) semantics, or null when it has no semantics modifier. */
    fun semantics(layoutNode: Any): SemanticsConfiguration?
}
