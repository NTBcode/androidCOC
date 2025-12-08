package com.cocauto.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import com.cocauto.logic.AttackRecorder
import com.cocauto.utils.CoordinateManager
import com.cocauto.utils.TouchAction
import kotlin.math.hypot

class RecordingOverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: ViewGroup? = null
    private var touchInterceptView: View? = null
    private var isRecording = false

    private val recordedActions = mutableListOf<TouchAction>()

    // --- BIẾN LOGIC GHI HÌNH ---
    private var lastActionEndTime = 0L
    private var tempStartX = 0
    private var tempStartY = 0
    private var actionStartTime = 0L

    @SuppressLint("ClickableViewAccessibility")
    fun startRecording(onStop: (String?, Int) -> Unit) {
        if (isRecording) return
        isRecording = true
        recordedActions.clear()
        lastActionEndTime = System.currentTimeMillis()

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // === LAYER 1: Màn hình cảm ứng (Full màn hình, ABSOLUTE) ===
        val interceptView = View(context)
        val interceptParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, // QUAN TRỌNG: Full màn hình
            PixelFormat.TRANSLUCENT
        )
        // Không set gravity hoặc x,y vì MATCH_PARENT sẽ tự full

        interceptView.setOnTouchListener { _, event ->
            val rawX = event.rawX
            val rawY = event.rawY
            val currentTime = System.currentTimeMillis()

            // Chuyển đổi tọa độ màn hình sang tọa độ Game
            val gamePoint = CoordinateManager.convertScreenToGame(context, rawX, rawY)

            val stopBtn = touchInterceptView?.tag as? Button

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    tempStartX = gamePoint.x
                    tempStartY = gamePoint.y
                    actionStartTime = currentTime
                }

                MotionEvent.ACTION_MOVE -> {
                }

                MotionEvent.ACTION_UP -> {
                    val duration = currentTime - actionStartTime
                    val delayBefore = if (recordedActions.isEmpty()) 0L else (actionStartTime - lastActionEndTime)
                    lastActionEndTime = currentTime

                    val dist = hypot((gamePoint.x - tempStartX).toDouble(), (gamePoint.y - tempStartY).toDouble())

                    val type: String
                    val finalEndX: Int
                    val finalEndY: Int

                    if (dist < 40) {
                        type = "CLICK"
                        finalEndX = tempStartX
                        finalEndY = tempStartY
                    } else {
                        type = "SWIPE"
                        finalEndX = gamePoint.x
                        finalEndY = gamePoint.y
                    }

                    recordedActions.add(TouchAction(type, tempStartX, tempStartY, finalEndX, finalEndY, duration, delayBefore))
                    stopBtn?.text = "STOP (${recordedActions.size})"
                }
            }
            true
        }

        touchInterceptView = interceptView
        try { windowManager.addView(touchInterceptView, interceptParams) } catch (e: Exception) {}

        // === LAYER 2: Nút Stop (Cũng dùng Absolute Coordinates) ===
        addStopButton(layoutFlag, onStop)
    }

    private fun addStopButton(layoutFlag: Int, onStop: (String?, Int) -> Unit) {
        val controlLayout = FrameLayout(context)
        val btnStop = Button(context).apply {
            text = "STOP (0)"
            textSize = 12f
            setTextColor(0xFFFFFFFF.toInt())
            background?.setTint(0xFFFF0000.toInt())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL // Chỉ căn giữa theo chiều ngang trong FrameLayout
            }
            setOnClickListener {
                stopRecording(onStop)
            }
        }
        controlLayout.addView(btnStop)

        // Gán nút Stop vào tag của view cảm ứng
        touchInterceptView?.tag = btnStop

        val controlParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, // Width full
            WindowManager.LayoutParams.WRAP_CONTENT, // Height wrap
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, // QUAN TRỌNG
            PixelFormat.TRANSLUCENT
        )
        controlParams.gravity = Gravity.TOP or Gravity.START
        controlParams.x = 0
        controlParams.y = 100 // Cách top 100px (Absolute)

        overlayView = controlLayout
        try { windowManager.addView(overlayView, controlParams) } catch (e: Exception) {}
    }

    private fun stopRecording(onStop: (String?, Int) -> Unit) {
        if (!isRecording) return
        isRecording = false

        try { if(touchInterceptView!=null) windowManager.removeView(touchInterceptView) } catch(e:Exception){}
        try { if(overlayView!=null) windowManager.removeView(overlayView) } catch(e:Exception){}

        if (recordedActions.isNotEmpty()) {
            val recorder = AttackRecorder(context)
            val path = recorder.saveRecording("Attack", recordedActions)

            if (path != null) {
                val count = recordedActions.size
                Toast.makeText(context, "✅ Đã lưu: $count thao tác!", Toast.LENGTH_LONG).show()
                onStop(path, count)
            } else {
                Toast.makeText(context, "❌ Lỗi lưu file!", Toast.LENGTH_SHORT).show()
                onStop(null, 0)
            }
        } else {
            Toast.makeText(context, "⚠️ Không có thao tác!", Toast.LENGTH_SHORT).show()
            onStop(null, 0)
        }
    }
}