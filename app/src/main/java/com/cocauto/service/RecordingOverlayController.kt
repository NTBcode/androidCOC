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

        // === LAYER 1: Màn hình cảm ứng (Chặn toàn bộ thao tác xuống game) ===
        val interceptView = View(context)
        val interceptParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        interceptView.setOnTouchListener { _, event ->
            val rawX = event.rawX
            val rawY = event.rawY
            val currentTime = System.currentTimeMillis()

            // Chuyển đổi tọa độ màn hình sang tọa độ Game
            val gamePoint = CoordinateManager.convertScreenToGame(context, rawX, rawY)

            // Lấy tham chiếu nút Stop để update số lượng
            val stopBtn = touchInterceptView?.tag as? Button

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    // 1. CHẠM: Chỉ lưu mốc thời gian và vị trí bắt đầu
                    tempStartX = gamePoint.x
                    tempStartY = gamePoint.y
                    actionStartTime = currentTime
                }

                MotionEvent.ACTION_MOVE -> {
                    // 2. DI CHUYỂN: KHÔNG LÀM GÌ CẢ
                    // Game bên dưới sẽ đứng yên. Bạn cứ tưởng tượng mình đang vẽ lên mặt kính.
                }

                MotionEvent.ACTION_UP -> {
                    // 3. NHẤC TAY: GHI DỮ LIỆU
                    val duration = currentTime - actionStartTime

                    // Tính delay so với thao tác trước
                    val delayBefore = if (recordedActions.isEmpty()) 0L else (actionStartTime - lastActionEndTime)
                    lastActionEndTime = currentTime

                    // Tính khoảng cách để phân loại Click hay Swipe
                    val dist = hypot((gamePoint.x - tempStartX).toDouble(), (gamePoint.y - tempStartY).toDouble())

                    val type: String
                    val finalEndX: Int
                    val finalEndY: Int

                    // Ngưỡng lọc rung tay: Dưới 40px tính là Click tại chỗ
                    if (dist < 40) {
                        type = "CLICK"
                        finalEndX = tempStartX
                        finalEndY = tempStartY
                    } else {
                        type = "SWIPE"
                        finalEndX = gamePoint.x
                        finalEndY = gamePoint.y
                    }

                    // --- CHỐT ĐƠN: 1 THAO TÁC = 1 DÒNG ---
                    recordedActions.add(TouchAction(type, tempStartX, tempStartY, finalEndX, finalEndY, duration, delayBefore))

                    // Update số lượng lên nút Stop
                    stopBtn?.text = "STOP (${recordedActions.size})"
                }
            }
            // QUAN TRỌNG: return true để "ăn" luôn sự kiện, không cho truyền xuống game
            true
        }

        touchInterceptView = interceptView
        try { windowManager.addView(touchInterceptView, interceptParams) } catch (e: Exception) {}

        // === LAYER 2: Nút Stop (Nằm đè lên Layer 1) ===
        addStopButton(layoutFlag, onStop)
    }

    private fun addStopButton(layoutFlag: Int, onStop: (String?, Int) -> Unit) {
        val controlLayout = FrameLayout(context)
        val btnStop = Button(context).apply {
            text = "STOP (0)"
            textSize = 12f
            setTextColor(0xFFFFFFFF.toInt())
            background?.setTint(0xFFFF0000.toInt())
            layoutParams = FrameLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = 80
            }
            setOnClickListener {
                stopRecording(onStop)
            }
        }
        controlLayout.addView(btnStop)

        // Gán nút Stop vào tag của view cảm ứng để bên kia lấy ra update text
        touchInterceptView?.tag = btnStop

        val controlParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        controlParams.gravity = Gravity.TOP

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