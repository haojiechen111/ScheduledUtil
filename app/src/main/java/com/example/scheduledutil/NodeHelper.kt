package com.example.scheduledutil

import android.graphics.Rect
import android.os.Build
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

object NodeHelper {

    private const val TAG = "NodeHelper"

    fun clickText(
        text: String,
        viewId: String,
        fallbackX: Float = 0f,
        fallbackY: Float = 0f,
        useFallback: Boolean = false
    ): Boolean {
        val service = AutoAccessibilityService.instance ?: return false

        for (root in collectRoots(service)) {
            if (tryClickInRoot(root, text, viewId, fallbackX, fallbackY, useFallback)) {
                return true
            }
        }

        if (useFallback && fallbackX > 0f && fallbackY > 0f) {
            GestureHelper.click(fallbackX, fallbackY)
            Log.i(TAG, "坐标兜底: $text ($fallbackX, $fallbackY)")
            return true
        }

        Log.w(TAG, "未找到可点击: $text viewId=$viewId")
        return false
    }

    fun containsText(text: String, viewId: String = ""): Boolean {
        val service = AutoAccessibilityService.instance ?: return false
        return collectRoots(service).any { root ->
            findMatchingNodes(root, text, viewId).isNotEmpty()
        }
    }

    /** 合并所有匹配文案节点的屏幕区域 */
    fun unionBoundsForText(text: String, viewId: String = ""): Rect? {
        val service = AutoAccessibilityService.instance ?: return null
        val union = Rect()
        var found = false
        for (root in collectRoots(service)) {
            for (node in findMatchingNodes(root, text, viewId)) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() <= 0 || rect.height() <= 0) continue
                if (!found) {
                    union.set(rect)
                    found = true
                } else {
                    union.union(rect)
                }
            }
        }
        return if (found) union else null
    }

    /** 飞书底部弹窗：中线以下为弹窗，中线以上为蒙层，点蒙层可关闭 */
    fun upperScrimTapPoints(): List<Pair<Float, Float>> {
        val service = AutoAccessibilityService.instance ?: return emptyList()
        val metrics = service.resources.displayMetrics
        val screenW = metrics.widthPixels.toFloat()
        val screenH = metrics.heightPixels.toFloat()
        val maxY = screenH / 2f - 72f
        val minY = 140f
        fun y(ratio: Float) = (screenH * ratio).coerceIn(minY, maxY)
        return listOf(
            screenW / 2f to y(0.30f),
            screenW / 2f to y(0.22f),
            screenW * 0.28f to y(0.28f),
            screenW * 0.72f to y(0.28f),
        )
    }

    /** 点击屏幕上方的蒙层区域（用于关闭底部半屏弹窗） */
    fun tapUpperScrim(): Boolean {
        val point = upperScrimTapPoints().firstOrNull() ?: return false
        GestureHelper.click(point.first, point.second)
        Log.i(TAG, "点击上蒙层: (${point.first}, ${point.second})")
        return true
    }

    private fun collectRoots(service: AutoAccessibilityService): List<AccessibilityNodeInfo> {
        val roots = linkedSetOf<AccessibilityNodeInfo>()
        service.rootInActiveWindow?.let { roots.add(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            service.windows?.forEach { window ->
                window.root?.let { roots.add(it) }
            }
        }
        return roots.toList()
    }

    private fun tryClickInRoot(
        root: AccessibilityNodeInfo,
        text: String,
        viewId: String,
        fallbackX: Float,
        fallbackY: Float,
        useFallback: Boolean
    ): Boolean {
        val nodes = findMatchingNodes(root, text, viewId)
        if (nodes.isEmpty()) return false

        for (node in nodes) {
            if (performClickOnNode(node, text)) return true
        }

        if (useFallback && fallbackX > 0f && fallbackY > 0f) {
            GestureHelper.click(fallbackX, fallbackY)
            Log.i(TAG, "节点存在但不可点，坐标兜底: $text")
            return true
        }
        return false
    }

    private fun findMatchingNodes(
        root: AccessibilityNodeInfo,
        text: String,
        viewId: String
    ): List<AccessibilityNodeInfo> {
        val byViewId = if (!TextUtils.isEmpty(viewId)) {
            root.findAccessibilityNodeInfosByViewId(viewId)
                .filter { matchesText(it, text) }
        } else {
            emptyList()
        }
        if (byViewId.isNotEmpty()) return byViewId

        val byText = root.findAccessibilityNodeInfosByText(text)
            .filter { matchesText(it, text) }
        if (byText.isNotEmpty()) return byText

        val traversed = mutableListOf<AccessibilityNodeInfo>()
        traverse(root) { node ->
            if (matchesText(node, text)) traversed.add(node)
        }
        return traversed
    }

    private fun matchesText(node: AccessibilityNodeInfo, text: String): Boolean {
        if (text.isBlank()) return true
        val t = node.text?.toString().orEmpty()
        val d = node.contentDescription?.toString().orEmpty()
        return t == text || d == text || t.contains(text) || d.contains(text)
    }

    private fun performClickOnNode(node: AccessibilityNodeInfo, label: String): Boolean {
        val clickable = findClickableNode(node)
        if (clickable != null) {
            val ok = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (ok) {
                Log.i(TAG, "节点点击成功: $label")
                return true
            }
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() > 0 && rect.height() > 0) {
            val cx = (rect.left + rect.right) / 2f
            val cy = (rect.top + rect.bottom) / 2f
            GestureHelper.click(cx, cy)
            Log.i(TAG, "手势点击区域: $label ($cx, $cy)")
            return true
        }
        return false
    }

    private fun findClickableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        node ?: return null
        if (node.isClickable) return node
        findClickableChild(node)?.let { return it }
        var parent = node.parent
        while (parent != null) {
            if (parent.isClickable) return parent
            parent = parent.parent
        }
        return null
    }

    private fun findClickableChild(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        node ?: return null
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (child.isClickable) return child
            findClickableChild(child)?.let { return it }
        }
        return null
    }

    private fun traverse(root: AccessibilityNodeInfo, block: (AccessibilityNodeInfo) -> Unit) {
        block(root)
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            traverse(child, block)
        }
    }

    /** 尝试关闭开屏广告/权限弹窗 */
    fun dismissCommonOverlays() {
        listOf("跳过", "关闭", "我知道了", "稍后", "取消", "不再提示").forEach { label ->
            clickText(label, "", 0f, 0f, useFallback = false)
        }
    }
}
