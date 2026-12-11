package com.bugsee.kmp.compose.internal

import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver

/** Same name as the Android SDK's key, which its `bugseeSecure()` sets and its walker reads. */
internal val BugseeSecureKey = SemanticsPropertyKey<Unit>("BugseeSecure")

internal object BugseeSecureElement : ModifierNodeElement<BugseeSecureNode>() {
    override fun create(): BugseeSecureNode = BugseeSecureNode()

    override fun update(node: BugseeSecureNode) {}

    override fun InspectorInfo.inspectableProperties() {
        name = "bugseeSecureHierarchy"
    }

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = "bugseeSecureHierarchy".hashCode()
}

/**
 * Makes its subtree secure in the view hierarchy:
 * - the key in its semantics is what the LayoutNode walk reads;
 * - [TraversableNode] is how the markers-only fallback, which has no semantics, finds that a
 *   marker is inside it.
 */
internal class BugseeSecureNode : Modifier.Node(), SemanticsModifierNode, TraversableNode {
    override val traverseKey: Any get() = TraverseKey

    override fun SemanticsPropertyReceiver.applySemantics() {
        this[BugseeSecureKey] = Unit
    }

    companion object TraverseKey
}
