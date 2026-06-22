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
