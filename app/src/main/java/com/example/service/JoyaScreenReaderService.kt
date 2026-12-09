package com.example.service

import android.accessibilityservice.AccessibilityService
import android.text.InputType
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.model.ScreenCapturePreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional AccessibilityService for user-requested reading of visible text.
 * Never records passwords, hidden fields, or protected windows, and never captures passively
 * unless the user explicitly asks to read the screen.
 */
class JoyaScreenReaderService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Deliberately passive: we do NOT harvest or upload screen text automatically on events.
    }

    override fun onInterrupt() {
        // No continuous capture to interrupt
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    fun captureVisibleScreenNow(): ScreenCapturePreview {
        val root = runCatching { rootInActiveWindow }.getOrNull()
            ?: return ScreenCapturePreview(
                text = "",
                sourceLabel = "Protected or unavailable window",
                skippedSensitiveCount = 0,
                isProtectedBlocked = true
            )

        val packageLabel = root.packageName?.toString() ?: "Active screen"
        val collected = mutableListOf<String>()
        val skippedCounter = intArrayOf(0)

        traverseAndFilter(root, collected, skippedCounter)

        val merged = collected.distinct().joinToString("\n").take(3500)
        val preview = ScreenCapturePreview(
            text = merged,
            sourceLabel = packageLabel,
            skippedSensitiveCount = skippedCounter[0],
            isProtectedBlocked = merged.isBlank() && skippedCounter[0] == 0
        )
        _latestPreview.value = preview
        return preview
    }

    private fun traverseAndFilter(
        node: AccessibilityNodeInfo?,
        output: MutableList<String>,
        skippedCounter: IntArray
    ) {
        if (node == null) return

        if (isSensitiveNode(node)) {
            skippedCounter[0]++
            return
        }

        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()
        if (!text.isNullOrBlank()) {
            output.add(text)
        } else if (!desc.isNullOrBlank() && desc.length > 2) {
            output.add(desc)
        }

        for (i in 0 until node.childCount) {
            traverseAndFilter(node.getChild(i), output, skippedCounter)
        }
    }

    private fun isSensitiveNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val inputType = node.inputType
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val isPasswordInput = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        if (isPasswordInput) return true

        val viewId = node.viewIdResourceName?.lowercase().orEmpty()
        val hint = node.hintText?.toString()?.lowercase().orEmpty()
        val sensitiveKeywords = listOf("password", "passcode", "pin", "otp", "cvv", "secret", "token")
        return sensitiveKeywords.any { kw -> viewId.contains(kw) || hint.contains(kw) }
    }

    companion object {
        @Volatile
        private var instance: JoyaScreenReaderService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _latestPreview = MutableStateFlow<ScreenCapturePreview?>(null)
        val latestPreview: StateFlow<ScreenCapturePreview?> = _latestPreview.asStateFlow()

        fun isServiceRunning(): Boolean = instance != null && _isConnected.value

        fun requestCapture(): ScreenCapturePreview? {
            return instance?.captureVisibleScreenNow()
        }

        fun clearCapturedPreview() {
            _latestPreview.value = null
        }

        fun stopScreenAccess() {
            _latestPreview.value = null
            runCatching { instance?.disableSelf() }
        }
    }
}
