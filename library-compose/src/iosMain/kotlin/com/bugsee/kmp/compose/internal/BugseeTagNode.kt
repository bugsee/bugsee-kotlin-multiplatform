package com.bugsee.kmp.compose.internal

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.uikit.LocalUIView
import platform.UIKit.UIView

/** Same name as the Android SDK's key, so both trees carry the tag under one name. */
internal val BugseeTagKey = SemanticsPropertyKey<String>("BugseeTag")

internal data class BugseeTagElement(val tag: String) : ModifierNodeElement<BugseeTagNode>() {
    override fun create(): BugseeTagNode = BugseeTagNode(tag)

    override fun update(node: BugseeTagNode) {
        node.tag = tag
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bugseeTag"
        properties["tag"] = tag
    }
}

/**
 * The iOS marker. Public Compose API only:
 * - the tag goes into the node's semantics, where the LayoutNode walk reads it;
 * - attach/detach keep [BugseeTagRegistry] up to date, which is how the walk finds the
 *   compositions on screen (there is no public way from UIKit to a Compose root); the first attach
 *   also installs the walk where the wrapper adapter asks for the tree
 *   ([ComposeViewHierarchy.install]);
 * - [TraversableNode] lets the markers-only fallback find a marker's nearest marked ancestor.
 */
internal class BugseeTagNode(var tag: String) :
    Modifier.Node(),
    SemanticsModifierNode,
    TraversableNode,
    CompositionLocalConsumerModifierNode {

    override val traverseKey: Any get() = TraverseKey

    override fun SemanticsPropertyReceiver.applySemantics() {
        this[BugseeTagKey] = tag
    }

    override fun onAttach() {
        BugseeTagRegistry.attached += this
        ComposeViewHierarchy.install()
    }

    override fun onDetach() {
        BugseeTagRegistry.attached -= this
    }

    /** The overlay view of the ComposeUIViewController (or Dialog layer) this node is in. */
    // LocalUIView is @ExperimentalComposeUiApi in 1.9.3 (compiled against), plain public in 1.12.
    @OptIn(ExperimentalComposeUiApi::class)
    fun hostView(): UIView? = runCatching { currentValueOf(LocalUIView) }.getOrNull()

    companion object TraverseKey
}

/** Attached markers. Compose on iOS attaches and detaches nodes on the main thread only. */
internal object BugseeTagRegistry {
    val attached: MutableSet<BugseeTagNode> = mutableSetOf()
}
