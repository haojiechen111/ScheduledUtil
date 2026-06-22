package com.example.scheduledutil


import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo


object NodePrinter {

    private const val TAG = "NodePrinter"

    fun printNodeTree() {

        val root =
            AutoAccessibilityService
                .instance
                ?.rootInActiveWindow
                ?: return

        Log.e(
            TAG,
            "========================"
        )

        printNode(root, 0)
    }

    private fun printNode(
        node: AccessibilityNodeInfo?,
        depth: Int
    ) {

        if (node == null) return

        val prefix = buildString {

            repeat(depth) {
                append("--")
            }
        }

        Log.e(
            TAG,
            """
$prefix
text=${node.text}
id=${node.viewIdResourceName}
class=${node.className}
clickable=${node.isClickable}
            """.trimIndent()
        )

        for (i in 0 until node.childCount) {

            printNode(
                node.getChild(i),
                depth + 1
            )
        }
    }
}