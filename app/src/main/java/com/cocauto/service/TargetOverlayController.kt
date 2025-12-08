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
import com.cocauto.R
import com.cocauto.utils.CoordinateManager
import timber.log.Timber
import kotlin.math.abs

class TargetOverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var targetView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var currentKey: String = ""

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    fun showTarget(key: String, label: String, onSaved: () -> Unit, onError: () -> Unit) {
        removeTarget()
        currentKey = key

        try {
            targetView = LayoutInflater.from(context).inflate(R.layout.layout_target_overlay, null)
            val btnSave = targetView?.findViewById<View>(R.id.btnSavePosition)
            val btnCancel = targetView?.findViewById<View>(R.id.btnCancel)

            val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }

            // 1. REVERT TO WRAP_CONTENT
            params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }

            // Calculate Target Coordinates (Intended Center)
            val savedPointScreen = CoordinateManager.getCoordinateForGesture(context, key)
            val displayMetrics = context.resources.displayMetrics
            val targetX: Int
            val targetY: Int

            if (savedPointScreen.x > 0 && savedPointScreen.y > 0) {
                targetX = savedPointScreen.x
                targetY = savedPointScreen.y
            } else {
                targetX = displayMetrics.widthPixels / 2
                targetY = displayMetrics.heightPixels / 2
            }

            // Initially set params to the target position (will be corrected in listener)
            params!!.x = targetX
            params!!.y = targetY

            // 3. IMPLEMENT ViewTreeObserver
            targetView?.viewTreeObserver?.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    val view = targetView ?: return
                    
                    if (view.width > 0 && view.height > 0) {
                        // Remove listener to prevent infinite loops
                        view.viewTreeObserver.removeOnGlobalLayoutListener(this)

                        // 4. Calculate Offset
                        val offsetX = view.width / 2
                        val offsetY = view.height / 2

                        params!!.x = targetX - offsetX
                        params!!.y = targetY - offsetY

                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (e: Exception) {
                            Timber.w(e, "Failed to update layout in listener")
                        }
                    }
                }
            })

            // Logic Kéo Thả (Draggable)
            val imgTarget = targetView?.findViewById<View>(R.id.imgTarget)
            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var isDragging = false

            imgTarget?.setOnTouchListener { _, event ->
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

                        if (abs(dx) > 10 || abs(dy) > 10) {
                            isDragging = true
                            params!!.x = initialX + dx
                            params!!.y = initialY + dy
                            windowManager.updateViewLayout(targetView, params)
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        true
                    }
                    else -> false
                }
            }

            btnSave?.setOnClickListener {
                val view = targetView ?: return@setOnClickListener
                
                // Calculate Center based on Current View Position + Half Size
                val centerX = params!!.x + (view.width / 2)
                val centerY = params!!.y + (view.height / 2)

                val gamePoint = CoordinateManager.convertScreenToGame(context, centerX.toFloat(), centerY.toFloat())
                CoordinateManager.saveCoordinate(context, currentKey, gamePoint.x, gamePoint.y)
                
                Toast.makeText(context, "✅ Đã lưu: ${gamePoint.x}, ${gamePoint.y}", Toast.LENGTH_SHORT).show()
                removeTarget()
                onSaved()
            }

            targetView?.findViewById<View>(R.id.btnCancel)?.setOnClickListener {
                removeTarget()
                onSaved()
            }

            windowManager.addView(targetView, params)
            
        } catch (e: Exception) {
            Timber.e(e, "Lỗi hiển thị Target Overlay")
            removeTarget()
            onError()
        }
    }

    fun removeTarget() {
        if (targetView != null) {
            try {
                windowManager.removeView(targetView)
            } catch (e: Exception) {
                Timber.w(e, "Lỗi khi remove Target view")
            }
            targetView = null
        }
    }
}