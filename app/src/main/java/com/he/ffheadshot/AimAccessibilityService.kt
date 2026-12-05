package com.he.ffheadshot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class AimAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    fun swipe(dx: Float, dy: Float) {
        val path = Path()
        val centerX = 540f
        val centerY = 1200f
        
        path.moveTo(centerX, centerY)
        path.lineTo(centerX + dx, centerY + dy)

        val gestureBuilder = GestureDescription.Builder()
        gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 30))
        dispatchGesture(gestureBuilder.build(), null, null)
    }

    companion object {
        var instance: AimAccessibilityService? = null
    }
}