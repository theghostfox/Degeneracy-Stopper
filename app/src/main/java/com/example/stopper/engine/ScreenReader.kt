package com.example.stopper.engine

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Liest gezielt kleine Ausschnitte der sichtbaren Oberfläche. Jede Suche ist nach Knotenzahl, Tiefe
 * und Zeit begrenzt, damit auch eine träge oder hängende App den Dienst nicht blockiert.
 */
class ScreenReader(private val service: AccessibilityService) {

    class AppWindow(val title: String?, val root: AccessibilityNodeInfo)

    /** Fenster der App, die gerade wirklich zu sehen sind (auch bei Split-Screen oder offener Tastatur). */
    fun windowsOf(pkg: String): List<AppWindow> {
        val found = service.windows.orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { window ->
                val root = window.root ?: return@mapNotNull null
                AppWindow(window.title?.toString(), root).takeIf { root.packageName?.toString() == pkg }
            }
        if (found.isNotEmpty()) return found
        val active = service.rootInActiveWindow?.takeIf { it.packageName?.toString() == pkg }
        return listOfNotNull(active?.let { AppWindow(null, it) })
    }

    fun hasVisibleId(windows: List<AppWindow>, ids: List<String>): Boolean = windows.any { window ->
        ids.any { id -> window.root.findAccessibilityNodeInfosByViewId(id).orEmpty().any { it.isVisibleToUser } }
    }

    /** Texte aus Knoten mit bekannten View-IDs. */
    fun textsById(windows: List<AppWindow>, ids: List<String>): List<String> = windows.flatMap { window ->
        ids.flatMap { id ->
            window.root.findAccessibilityNodeInfosByViewId(id).orEmpty().mapNotNull { it.label() }
        }
    }

    fun visibleTexts(windows: List<AppWindow>, maxNodes: Int): List<String> {
        val texts = LinkedHashSet<String>()
        windows.forEach { window ->
            walk(window.root, maxNodes, skipWebContent = false) { node ->
                node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(texts::add)
                node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(texts::add)
            }
        }
        return texts.toList()
    }

    class ToolbarText(val text: String, val isUrlField: Boolean)

    /**
     * Rückfallebene für unbekannte Browser-Layouts. Der Seiteninhalt selbst wird übersprungen, sonst
     * würde schon ein Artikel gesperrt, der eine blockierte Domain nur erwähnt.
     */
    fun toolbarTexts(windows: List<AppWindow>): List<ToolbarText> {
        val result = ArrayList<ToolbarText>()
        windows.forEach { window ->
            walk(window.root, MAX_TOOLBAR_NODES, skipWebContent = true) { node ->
                val isUrlField = node.isEditable ||
                    node.viewIdResourceName?.let(BrowserCatalog::looksLikeUrlBarId) == true
                listOfNotNull(node.text, node.contentDescription).forEach { raw ->
                    val text = raw.toString().trim()
                    if (text.isNotEmpty() && (isUrlField || text.contains('.'))) {
                        result += ToolbarText(text, isUrlField)
                    }
                }
            }
        }
        return result
    }

    private inline fun walk(
        root: AccessibilityNodeInfo,
        maxNodes: Int,
        skipWebContent: Boolean,
        visit: (AccessibilityNodeInfo) -> Unit
    ) {
        val deadline = SystemClock.uptimeMillis() + MAX_WALK_MS
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(root to 0)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes && SystemClock.uptimeMillis() < deadline) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (skipWebContent && node.className?.toString() in WEB_CONTENT_CLASSES) continue
            if (!node.isPassword) visit(node)
            if (depth >= MAX_DEPTH) continue
            for (i in 0 until node.childCount) {
                if (queue.size + visited >= maxNodes) break
                node.getChild(i)?.let { queue.addLast(it to depth + 1) }
            }
        }
    }

    private fun AccessibilityNodeInfo.label(): String? =
        sequenceOf(text, contentDescription).mapNotNull { it?.toString()?.trim() }.firstOrNull { it.isNotEmpty() }

    private companion object {
        const val MAX_TOOLBAR_NODES = 160
        const val MAX_DEPTH = 24
        const val MAX_WALK_MS = 400L
        val WEB_CONTENT_CLASSES = setOf("android.webkit.WebView", "org.mozilla.geckoview.GeckoView")
    }
}
