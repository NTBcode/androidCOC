package com.cocauto.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.view.*
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.Toast
import com.cocauto.R // Đảm bảo bạn có icon tâm ngắm (ví dụ: ic_target)
import com.cocauto.utils.CoordinateManager
import kotlin.math.abs

class TargetOverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var targetView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var currentKey: String = ""

    // Kích thước của cái tâm ngắm (Ví dụ 60x60 pixel)
    private val targetSize = 150

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    fun showTarget(key: String, label: String, onSaved: () -> Unit) {
        removeTarget()
        currentKey = key

        // 1. Tạo View Tâm Ngắm (Floating Widget)
        // Đây là layout nhỏ gọn, chỉ chứa cái tâm ngắm và nút Lưu/Hủy bên cạnh
        targetView = LayoutInflater.from(context).inflate(R.layout.layout_target_overlay, null)

        // Setup các nút trong View
        // Giả sử layout_target_overlay có 1 ImageView (id: imgTarget) và 1 nút Save, 1 nút Cancel
        val btnSave = targetView?.findViewById<View>(R.id.btnSavePosition)
        val btnCancel = targetView?.findViewById<View>(R.id.btnCancel)

        // Ẩn nút Cancel đi cho đỡ rối, hoặc để tùy ý
        // btnCancel?.visibility = View.GONE

        // 2. Cấu hình WindowManager cho cái tâm
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, // Cho phép kéo đè lên status bar
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // Lấy vị trí cũ để hiển thị lại
            val savedPointScreen = CoordinateManager.getCoordinateForGesture(context, key)
            if (savedPointScreen.x > 0 && savedPointScreen.y > 0) {
                // Trừ đi nửa kích thước để tâm của View trùng với tọa độ
                x = savedPointScreen.x - (targetSize / 2)
                y = savedPointScreen.y - (targetSize / 2)
            } else {
                x = 300
                y = 500
            }
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
        }

        // 3. Logic Kéo Thả (Draggable) - CHUẨN AUTO CLICKER
        val imgTarget = targetView?.findViewById<View>(R.id.imgTarget) // Cái hình tròn tâm ngắm

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        imgTarget?.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params!!.x
                    initialY = params!!.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()

                    // Chỉ di chuyển nếu kéo > 10px (tránh rung tay)
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        isDragging = true
                        params!!.x = initialX + dx
                        params!!.y = initialY + dy
                        windowManager.updateViewLayout(targetView, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    // Khi thả tay ra, đây chính là vị trí chốt
                    true
                }
                else -> false
            }
        }

        // 4. Xử lý Lưu Tọa Độ
        btnSave?.setOnClickListener {
            // Lấy tọa độ trung tâm của cái View hiện tại
            // ĐÂY LÀ TỌA ĐỘ MÀN HÌNH THỰC TẾ (Screen Coordinate)
            val centerX = params!!.x + (targetView!!.width / 2)
            val centerY = params!!.y + (targetView!!.height / 2) // Điều chỉnh offset nếu nút save làm lệch tâm

            // Lưu ý: Bạn cần căn chỉnh sao cho centerX/Y trúng vào cái tâm đỏ của hình ảnh
            // Nếu nút Save nằm cạnh tâm, bạn có thể phải lấy tọa độ của riêng cái imgTarget
            val location = IntArray(2)
            imgTarget?.getLocationOnScreen(location)
            val exactCenterX = location[0] + (imgTarget!!.width / 2)
            val exactCenterY = location[1] + (imgTarget!!.height / 2)

            // Convert sang Game Coordinate để lưu trữ (cho đa thiết bị)
            val gamePoint = CoordinateManager.convertScreenToGame(context, exactCenterX.toFloat(), exactCenterY.toFloat())

            CoordinateManager.saveCoordinate(context, currentKey, gamePoint.x, gamePoint.y)
            Toast.makeText(context, "✅ Đã lưu: ${gamePoint.x}, ${gamePoint.y}", Toast.LENGTH_SHORT).show()
            removeTarget()
            onSaved()
        }

        // Nút Hủy
        targetView?.findViewById<View>(R.id.btnCancel)?.setOnClickListener {
            removeTarget()
            onSaved()
        }

        try {
            windowManager.addView(targetView, params)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun removeTarget() {
        if (targetView != null) {
            try {
                windowManager.removeView(targetView)
            } catch (e: Exception) {}
            targetView = null
        }
    }
}