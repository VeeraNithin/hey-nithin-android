package com.ngi.heynithin.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.ngi.heynithin.model.ScreenElement

class HeyNithinAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: HeyNithinAccessibilityService? = null
            private set

        val isRunning: Boolean
            get() = instance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }

    fun getForegroundPackage(): String {
        return rootInActiveWindow?.packageName?.toString() ?: "unknown"
    }

    fun captureScreenElements(maxItems: Int = 45): Pair<String, List<ScreenElement>> {
        val root = rootInActiveWindow ?: return Pair("unknown", emptyList())
        val pkg = root.packageName?.toString() ?: "unknown"
        if (SafetyGuard.isPackageBlocked(pkg)) {
            return Pair("BLOCKED_SENSITIVE_APP:$pkg", emptyList())
        }

        val elements = mutableListOf<ScreenElement>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty() && elements.size < maxItems) {
            val node = queue.removeFirst()

            // Strictly skip password fields for security & Play Store compliance
            if (node.isPassword) continue

            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val text = SafetyGuard.redactSensitiveText(rawText)
            val desc = SafetyGuard.redactSensitiveText(rawDesc)
            val clickable = node.isClickable
            val editable = node.isEditable

            if ((text.isNotEmpty() || desc.isNotEmpty() || editable) && node.isVisibleToUser) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 8 && rect.height() > 8) {
                    elements.add(
                        ScreenElement(
                            index = elements.size + 1,
                            text = text.take(80),
                            contentDesc = desc.take(60),
                            className = node.className?.toString()?.substringAfterLast('.') ?: "View",
                            clickable = clickable,
                            editable = editable,
                            centerX = rect.centerX(),
                            centerY = rect.centerY()
                        )
                    )
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return Pair(pkg, elements)
    }

    fun formatScreenForPrompt(): String {
        val (pkg, items) = captureScreenElements()
        if (pkg.startsWith("BLOCKED_SENSITIVE_APP")) {
            return "SCREEN_BLOCKED: User is on a protected banking/UPI/authenticator app ($pkg). Do not tap or read."
        }
        if (items.isEmpty()) {
            return "App: $pkg | No readable UI nodes."
        }
        val sb = StringBuilder("Current App: $pkg\nUI Elements:\n")
        for (el in items) {
            val label = buildString {
                if (el.text.isNotEmpty()) append("\"${el.text}\" ")
                if (el.contentDesc.isNotEmpty()) append("[desc:${el.contentDesc}] ")
            }.trim()
            val flags = buildString {
                if (el.clickable) append("CLICK ")
                if (el.editable) append("INPUT ")
            }.trim()
            sb.append("#${el.index} ${el.className} $label (${el.centerX},${el.centerY}) $flags\n")
        }
        return sb.toString()
    }

    fun tapAt(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun scroll(direction: String): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val startY = if (direction.equals("up", ignoreCase = true)) dm.heightPixels * 0.30f else dm.heightPixels * 0.75f
        val endY = if (direction.equals("up", ignoreCase = true)) dm.heightPixels * 0.75f else dm.heightPixels * 0.25f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun typeIntoFocusedOrFirstInput(textToType: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root) ?: return false
        if (target.isPassword) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToType)
        }
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isPassword) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val focused = findEditableNode(child)
            if (focused != null) return focused
        }
        if (node.isEditable && node.isVisibleToUser) return node
        return null
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
}
