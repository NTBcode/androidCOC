package com.cocauto.utils

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import kotlin.coroutines.resume

class GestureDispatcher(private val service: AccessibilityService) {

    private val context: Context = service

    // --- HÀM CLICK GAME (Playback dùng hàm này) ---
    @RequiresApi(Build.VERSION_CODES.N)
    suspend fun tap(gameX: Float, gameY: Float): Boolean {
        // Playback truyền vào tọa độ Game (đã lưu)
        // Ta cần convert nó ra tọa độ Màn hình thực để click
        val screenPoint = gameToScreen(gameX, gameY)
        return performGesture(screenPoint.first, screenPoint.second, screenPoint.first, screenPoint.second, 50L)
    }

    @RequiresApi(Build.VERSION_CODES.N)
    suspend fun swipe(gameX1: Float, gameY1: Float, gameX2: Float, gameY2: Float, duration: Long): Boolean {
        val start = gameToScreen(gameX1, gameY1)
        val end = gameToScreen(gameX2, gameY2)
        return performGesture(start.first, start.second, end.first, end.second, duration)
    }

    // --- LOGIC CHUYỂN ĐỔI: GAME -> SCREEN ---
    private fun gameToScreen(gameX: Float, gameY: Float): Pair<Float, Float> {
        val realScreen = CoordinateManager.getRealScreenSize(context)
        val gameRes = CoordinateManager.getGameResolution(context)

        // Nếu chưa có Game Res (chưa chạy lần nào), dùng tạm Real Screen
        if (gameRes.x == 0 || gameRes.y == 0) return Pair(gameX, gameY)

        val screenX = (gameX / gameRes.x) * realScreen.x
        val screenY = (gameY / gameRes.y) * realScreen.y

        return Pair(screenX, screenY)
    }

    // --- HÀM DÙNG CHO RECORDING (PASS-THROUGH) ---
    fun tapScreenDirect(screenX: Float, screenY: Float) {
        val path = Path().apply { moveTo(screenX, screenY); lineTo(screenX, screenY) }
        dispatchPath(path, 50)
    }

    fun swipeScreenDirect(x1: Float, y1: Float, x2: Float, y2: Float, duration: Long) {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        dispatchPath(path, duration)
    }

    private fun dispatchPath(path: Path, duration: Long) {
        try {
            val builder = GestureDescription.Builder()
            val stroke = GestureDescription.StrokeDescription(path, 0, if (duration < 10) 10 else duration)
            builder.addStroke(stroke)
            service.dispatchGesture(builder.build(), null, null)
        } catch (e: Exception) {
            Timber.e("Dispatch Error: ${e.message}")
        }
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private suspend fun performGesture(startX: Float, startY: Float, endX: Float, endY: Float, duration: Long): Boolean = suspendCancellableCoroutine { continuation ->
        val path = Path().apply { moveTo(startX, startY); lineTo(endX, endY) }
        val builder = GestureDescription.Builder()
        try {
            val safeDuration = if (duration <= 0) 10L else duration
            val stroke = GestureDescription.StrokeDescription(path, 0, safeDuration)
            builder.addStroke(stroke)
            service.dispatchGesture(builder.build(), object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { if (continuation.isActive) continuation.resume(true) }
                override fun onCancelled(gestureDescription: GestureDescription?) { if (continuation.isActive) continuation.resume(false) }
            }, null)
        } catch (e: Exception) { if (continuation.isActive) continuation.resume(false) }
    }
}