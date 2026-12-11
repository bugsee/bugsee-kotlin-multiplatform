package com.bugsee.kmp.compose.internal

import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.bugsee.kmp.internal.BugseeManagedHierarchy
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.toKString
import kotlinx.cinterop.useContents
import platform.UIKit.UIView
import platform.objc.class_getName
import platform.objc.object_getClass
import kotlin.math.round

/**
 * Builds the "managed" view tree the iOS SDK asks the wrapper for ("vh") from the Compose content
 * on screen: every composition that has a [com.bugsee.kmp.compose.bugseeTag] marker attached.
 * Compose on iOS draws into one UIView, so the SDK's own walk sees none of it. The main library's
 * wrapper adapter answers the request with [BugseeManagedHierarchy.capture], which [install]
 * sets to [captureJson].
 *
 * - Full tree: the composition's LayoutNodes, through compose-ui internals ([ComposeTreeAccess]).
 *   Nodes are named by tag, semantics or layout, in the Android SDK's order.
 * - Fallback: when the internals do not link or throw (an app on a Compose Multiplatform version
 *   whose internals differ), the markers alone, through public API: their tags, bounds and nesting.
 *
 * Node format follows the Android SDK's Compose nodes (class_name, id, bounds, bugsee_tag,
 * test_tag, role, secure, options.compose); bounds are UIWindow points, as the iOS SDK's native
 * nodes. No text is read or sent. A secure node's subtree keeps its structure but not its tags, by
 * the Android SDK's rule (isNodeSecure): a password field, a field with a sensitive autofill
 * content type, or content marked with [com.bugsee.kmp.compose.bugseeSecureHierarchy] (iOS
 * `BugseeProtect`). The fallback has no semantics: it withholds the tags of markers inside
 * `BugseeProtect`, which it finds through public API, but cannot tell a password or content type
 * field.
 *
 * Main thread only: the SDK asks on the main thread, the thread Compose runs on.
 */
internal object ComposeViewHierarchy {
    private const val MAX_DEPTH = 512
    private const val MAX_NODES = 5000
    private const val UNKNOWN = "@Composable"

    private class Stats {
        var emitted = 0
        var truncated = false
    }

    /** Window-point bounds of what is visible of a node; [clippedAway] when none of it is. */
    private class Bounds(val points: DoubleArray?, val clippedAway: Boolean)

    private class Root(val layoutNode: Any?, val hostView: UIView?, val markers: MutableList<BugseeTagNode>)

    /** compose-ui internals; tests put a failing one here to exercise the fallback. */
    internal var treeAccess: ComposeTreeAccess = ComposeInternals

    /** Puts [captureJson] where the wrapper adapter asks for the tree. Main thread, idempotent. */
    fun install() {
        if (BugseeManagedHierarchy.capture == null) {
            BugseeManagedHierarchy.capture = ::captureJson
        }
    }

    fun captureJson(): String? = capture()?.toJson()

    /** The managed tree, or null when no marked composition is on screen. */
    fun capture(): VhNode? {
        val markers = BugseeTagRegistry.attached.filter { it.isAttached }
        if (markers.isEmpty()) return null

        var stats = Stats()
        var mode = "layout_nodes"
        var failure: String? = null
        val roots: List<VhNode> = try {
            layoutNodeRoots(markers, stats)
        } catch (t: Throwable) {
            // IrLinkageError (internals this library was compiled against are not in the app's
            // Compose), or anything else the walk ran into: the markers alone, public API only.
            mode = "markers"
            failure = "${t::class.simpleName}: ${t.message}"
            stats = Stats()
            markerRoots(markers)
        }
        if (roots.isEmpty()) return null

        val top = VhNode("ComposeMultiplatform", "compose", null)
        // Which tree this is, and why it is not the full one: for whoever reads the report.
        top.options["mode"] = mode
        failure?.let { top.options["fallback_reason"] = it }
        if (stats.truncated) top.truncated = true
        top.subitems += roots
        return top
    }

    // ---- Full tree: LayoutNode walk (compose-ui internals) ----

    private fun layoutNodeRoots(markers: List<BugseeTagNode>, stats: Stats): List<VhNode> {
        val roots = mutableListOf<Root>()
        for (marker in markers) {
            val root = treeAccess.rootOf(marker)
            val known = roots.firstOrNull { it.layoutNode === root }
            if (known != null) {
                known.markers += marker
            } else {
                roots += Root(root, marker.hostView(), mutableListOf(marker))
            }
        }
        return roots.filter { it.isOnScreen() }.map { root ->
            val vh = rootNode(root)
            val layoutNode = root.layoutNode!!
            vh.id = (layoutNode as LayoutInfo).semanticsId.toString()
            for (child in treeAccess.children(layoutNode)) {
                walk(child, vh.subitems, 1, stats, inheritedSecure = false)
            }
            vh
        }
    }

    private fun walk(
        layoutNode: Any,
        out: MutableList<VhNode>,
        depth: Int,
        stats: Stats,
        inheritedSecure: Boolean,
    ) {
        if (depth >= MAX_DEPTH || stats.emitted >= MAX_NODES) {
            stats.truncated = true
            return
        }
        val info = layoutNode as LayoutInfo
        if (!info.isPlaced) return
        val bounds = boundsOf(info)
        if (bounds.clippedAway) {
            // Scrolled out, or a closed drawer: nothing of it is on screen, and every descendant's
            // bounds are clipped by this node's, so the whole subtree goes.
            return
        }

        val config = treeAccess.semantics(layoutNode)
        // A secure node makes its subtree secure, by the Android SDK's rule (isNodeSecure): the SDK
        // masks it, and its tags must not describe it either.
        val marksSecure = config != null && isSecure(config)
        val secure = inheritedSecure || marksSecure
        val policyClass = treeAccess.measurePolicy(layoutNode)::class
        val policyName = policyClass.qualifiedName ?: policyClass.simpleName
        // A node is named by its semantics only when they say what it is. Semantics that only
        // describe drawing (Modifier.background sets Shape) name nothing: such a node is named by
        // its layout, or is an implementation layer.
        val semanticName = config?.let { nameFromSemantics(it, withholdTags = secure) }
            ?.takeIf { it != UNKNOWN }
        val hasTestTag = !secure && config?.contains(SemanticsProperties.TestTag) == true
        // A node that makes its subtree secure stays in the tree even without a name, so the secure
        // region does not vanish with its tags.
        val className = semanticName
            ?: nameFromMeasurePolicy(policyName)
            ?: UNKNOWN.takeIf { hasTestTag || marksSecure }
        val children = treeAccess.children(layoutNode)
        if (className == null) {
            // Nothing to name it by: an implementation layer. Its children go up a level.
            for (child in children) walk(child, out, depth + 1, stats, secure)
            return
        }

        val vh = VhNode(className, info.semanticsId.toString(), bounds.points)
        if (secure) vh.props["secure"] = true
        config?.let { putSemantics(it, vh, withholdTags = secure) }
        vh.options["compose"] = true
        stats.emitted++
        out += vh
        for (child in children) walk(child, vh.subitems, depth + 1, stats, secure)
    }

    private fun boundsOf(info: LayoutInfo): Bounds = runCatching {
        boundsOf(info.coordinates, info.density.density)
    }.getOrElse { Bounds(null, clippedAway = false) }

    /**
     * boundsInWindow clips the node to every layout between it and the root. A node that has a
     * size but nothing left after clipping is out of view; a node with no size (a Spacer) is not.
     */
    private fun boundsOf(coordinates: LayoutCoordinates, density: Float): Bounds {
        if (!coordinates.isAttached) return Bounds(null, clippedAway = false)
        val visible = coordinates.boundsInWindow()
        val size = coordinates.size
        val clippedAway = visible.isEmpty && size.width > 0 && size.height > 0
        return Bounds(if (clippedAway) null else visible.toPoints(density), clippedAway)
    }

    // ---- Fallback: markers only (public API) ----

    private fun markerRoots(allMarkers: List<BugseeTagNode>): List<VhNode> {
        val bounds = allMarkers.associateWith(::markerBounds)
        // A marker clipped out of view goes, as in the full walk; the markers inside it are
        // clipped by it, so they go too.
        val markers = allMarkers.filter { !bounds.getValue(it).clippedAway }
        val nodes = markers.associateWith { marker ->
            val points = bounds.getValue(marker).points
            // Inside BugseeProtect: kept for the structure, without its tag. Password and content
            // type fields are Compose's own semantics, out of reach here.
            if (marker.findNearestAncestor(BugseeSecureNode.TraverseKey) != null) {
                VhNode(UNKNOWN, marker.hashCode().toString(), points).apply {
                    props["secure"] = true
                    options["compose"] = true
                }
            } else {
                VhNode(marker.tag, marker.hashCode().toString(), points).apply {
                    props["bugsee_tag"] = marker.tag
                    options["compose"] = true
                }
            }
        }
        val roots = mutableListOf<Root>()
        for (marker in markers) {
            val vh = nodes.getValue(marker)
            val parent = marker.findNearestAncestor()?.let(nodes::get)
            if (parent != null) {
                parent.subitems += vh
                continue
            }
            val host = marker.hostView()
            val root = roots.firstOrNull { it.hostView === host }
                ?: Root(null, host, mutableListOf()).also { roots += it }
            root.markers += marker
        }
        return roots.filter { it.isOnScreen() }.map { root ->
            rootNode(root).apply { root.markers.forEach { subitems += nodes.getValue(it) } }
        }
    }

    /**
     * The bounds at the marker's place in the modifier chain: a layout modifier after it (Button's
     * minimum touch target, padding) is included, so they can be larger than the node's own.
     */
    private fun markerBounds(marker: BugseeTagNode): Bounds = runCatching {
        boundsOf(marker.requireLayoutCoordinates(), marker.requireDensity().density)
    }.getOrElse { Bounds(null, clippedAway = false) }

    // ---- Shared ----

    /** A composition whose host view is not in a window (a hidden tab, a popped screen) is skipped. */
    private fun Root.isOnScreen(): Boolean = hostView == null || hostView.window != null

    private fun rootNode(root: Root): VhNode {
        val host = root.hostView
        val vh = VhNode("ComposeRoot", "root", host?.let(::windowFrame))
        vh.options["compose"] = true
        host?.let { vh.options["host_view"] = className(it) }
        return vh
    }

    private fun windowFrame(view: UIView): DoubleArray =
        view.convertRect(view.bounds, toView = null).useContents {
            doubleArrayOf(origin.x, origin.y, size.width, size.height).map(::round2).toDoubleArray()
        }

    @OptIn(BetaInteropApi::class)
    private fun className(view: UIView): String =
        object_getClass(view)?.let { class_getName(it)?.toKString() } ?: "?"

    private fun Rect.toPoints(density: Float): DoubleArray = doubleArrayOf(
        round2(left / density.toDouble()),
        round2(top / density.toDouble()),
        round2(width / density.toDouble()),
        round2(height / density.toDouble()),
    )

    private fun round2(value: Double): Double = round(value * 100) / 100

    /**
     * Whether [config] makes its node secure, as the Android SDK's isSensitiveSemanticsConfig: a
     * password field, a sensitive autofill content type, or the BugseeSecure key.
     */
    private fun isSecure(config: SemanticsConfiguration): Boolean =
        SemanticsProperties.Password in config ||
            BugseeSecureKey in config ||
            config.getOrNull(SemanticsProperties.ContentType)?.isSensitive() == true

    /** The Android SDK's SensitiveAutofillHints: password and credit card types. */
    private val sensitiveContentTypes = listOf(
        ContentType.Password,
        ContentType.NewPassword,
        ContentType.CreditCardNumber,
        ContentType.CreditCardSecurityCode,
        ContentType.CreditCardExpirationDate,
        ContentType.CreditCardExpirationMonth,
        ContentType.CreditCardExpirationYear,
        ContentType.CreditCardExpirationDay,
    )

    /**
     * On iOS a content type is a bit set that `+` unites (ContentType.skiko.kt), so a type holds
     * another when adding it changes nothing; this covers combined types such as
     * `EmailAddress + Password`. That relies on how Compose Multiplatform implements ContentType,
     * which public API does not promise (CMP-7154 plans to rework autofill): should it change, the
     * check would answer "not sensitive" without any error. The direct comparison keeps a single
     * type, the common case, secure then; ComposeViewHierarchyIosTest's content type test catches
     * the change on that version (scripts/test-compose-versions.sh).
     */
    private fun ContentType.isSensitive(): Boolean =
        sensitiveContentTypes.any { this == it || this + it == this }

    /**
     * Names a node by its semantics, in the Android SDK's order (ViewHierarchyComposeHelper). A
     * secure node is not named by its tag, which the app wrote, but by what Compose says it is.
     */
    private fun nameFromSemantics(config: SemanticsConfiguration, withholdTags: Boolean): String {
        if (!withholdTags) config.getOrNull(BugseeTagKey)?.let { return it }
        config.getOrNull(SemanticsProperties.Role)?.let { return it.toString() }
        return when {
            SemanticsProperties.PaneTitle in config -> "Pane"
            SemanticsProperties.EditableText in config -> "TextField"
            SemanticsProperties.Text in config -> "Text"
            SemanticsProperties.Heading in config -> "Heading"
            // A Slider reports its value as a progress range too; only it can set the value.
            SemanticsProperties.ProgressBarRangeInfo in config ->
                if (SemanticsActions.SetProgress in config) "Slider" else "ProgressIndicator"
            SemanticsProperties.SelectableGroup in config -> "SelectableGroup"
            SemanticsProperties.CollectionInfo in config -> when {
                SemanticsProperties.VerticalScrollAxisRange in config -> "LazyColumn"
                SemanticsProperties.HorizontalScrollAxisRange in config -> "LazyRow"
                else -> "LazyCollection"
            }
            SemanticsProperties.VerticalScrollAxisRange in config -> "ScrollableColumn"
            SemanticsProperties.HorizontalScrollAxisRange in config -> "ScrollableRow"
            SemanticsActions.OnClick in config -> "Clickable"
            config.getOrNull(SemanticsProperties.IsTraversalGroup) == true -> "Container"
            else -> UNKNOWN
        }
    }

    /** Layout containers have no semantics; their measure policy's class names them. */
    private fun nameFromMeasurePolicy(policy: String?): String? {
        if (policy == null) return null
        return when {
            "ColumnMeasurePolicy" in policy -> "Column"
            "RowMeasurePolicy" in policy -> "Row"
            "BoxMeasurePolicy" in policy -> "Box"
            "SpacerMeasurePolicy" in policy -> "Spacer"
            "SurfaceMeasurePolicy" in policy -> "Surface"
            "BoxWithConstraints" in policy -> "BoxWithConstraints"
            "LazyLayoutMeasurePolicy" in policy || "LazyListMeasurePolicy" in policy -> "LazyList"
            "LazyGridMeasurePolicy" in policy -> "LazyGrid"
            "Scaffold" in policy -> "Scaffold"
            "SubcomposeLayout" in policy -> "SubcomposeLayout"
            else -> null
        }
    }

    /**
     * Presence and identifiers only: no Text, EditableText, ContentDescription or PaneTitle values.
     * A secure node keeps its structure (role, flags) but not its tags.
     */
    private fun putSemantics(config: SemanticsConfiguration, vh: VhNode, withholdTags: Boolean) {
        if (!withholdTags) {
            config.getOrNull(BugseeTagKey)?.let { vh.props["bugsee_tag"] = it }
            config.getOrNull(SemanticsProperties.TestTag)?.let { vh.props["test_tag"] = it }
        }
        config.getOrNull(SemanticsProperties.Role)?.let { vh.props["role"] = it.toString() }
        if (SemanticsActions.OnClick in config) vh.options["clickable"] = true
        vh.options["enabled"] = SemanticsProperties.Disabled !in config
        config.getOrNull(SemanticsProperties.Focused)?.let { vh.options["focused"] = it }
        config.getOrNull(SemanticsProperties.Selected)?.let { vh.options["selected"] = it }
        if (SemanticsProperties.HideFromAccessibility in config) vh.options["hide_from_accessibility"] = true
    }
}

/** One node of the managed tree, serialised in the iOS / Android view tree node format. */
internal class VhNode(val className: String, var id: String, val bounds: DoubleArray?) {
    val props: MutableMap<String, Any> = linkedMapOf()
    val options: MutableMap<String, Any> = linkedMapOf()
    val subitems: MutableList<VhNode> = mutableListOf()
    var truncated: Boolean = false

    fun toJson(): String = StringBuilder().also { write(it) }.toString()

    private fun write(sb: StringBuilder) {
        sb.append("{\"class_name\":").appendJson(className)
        sb.append(",\"id\":").appendJson(id)
        bounds?.let { b -> sb.append(",\"bounds\":[").append(b.joinToString(",")).append(']') }
        for ((key, value) in props) sb.append(',').appendJson(key).append(':').appendJson(value)
        if (truncated) sb.append(",\"truncated\":true")
        if (options.isNotEmpty()) {
            sb.append(",\"options\":{")
            options.entries.forEachIndexed { i, (key, value) ->
                if (i > 0) sb.append(',')
                sb.appendJson(key).append(':').appendJson(value)
            }
            sb.append('}')
        }
        if (subitems.isNotEmpty()) {
            sb.append(",\"subitems\":[")
            subitems.forEachIndexed { i, child ->
                if (i > 0) sb.append(',')
                child.write(sb)
            }
            sb.append(']')
        }
        sb.append('}')
    }
}

private fun StringBuilder.appendJson(value: Any): StringBuilder = when (value) {
    is Boolean, is Int, is Long, is Double -> append(value.toString())
    else -> {
        append('"')
        for (c in value.toString()) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
        }
        append('"')
    }
}
