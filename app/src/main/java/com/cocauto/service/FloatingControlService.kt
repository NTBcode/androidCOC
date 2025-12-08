package com.cocauto.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import com.cocauto.R
import com.cocauto.utils.CoordinateManager
import com.cocauto.utils.SettingsManager
import kotlinx.coroutines.*
import timber.log.Timber
import java.io.File

class FloatingControlService : Service() {
    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var isExpanded = false
    private var isBotRunning = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tvLog: TextView? = null
    private val logLines = mutableListOf<String>()
    private lateinit var targetController: TargetOverlayController
    private lateinit var recordingController: RecordingOverlayController

    companion object {
        const val ACTION_PERMISSION_GRANTED = "com.cocauto.ACTION_PERMISSION_GRANTED"
        const val NOTIFICATION_ID = 1001
    }

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_PERMISSION_GRANTED) {
                addLog("✅ Đã cấp quyền")
                serviceScope.launch {
                    delay(1000)
                    showInitialStatus()
                    isExpanded = true
                    floatingView?.findViewById<View>(R.id.expandedLayout)?.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, createNotification())
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        targetController = TargetOverlayController(this)
        recordingController = RecordingOverlayController(this)
        createFloatingView()

        val filter = IntentFilter(ACTION_PERMISSION_GRANTED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(permissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(permissionReceiver, filter)
        }
    }

    @SuppressLint("InflateParams")
    private fun createFloatingView() {
        try {
            floatingView = LayoutInflater.from(this).inflate(R.layout.layout_floating_control, null)

            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }

            params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 100
            }

            setupUI()
            setupDraggable()
            windowManager?.addView(floatingView, params)
        } catch (e: Exception) {
            Timber.e(e, "Lỗi khi tạo Floating View")
            stopSelf()
        }
    }

    private fun setupUI() {
        val v = floatingView ?: return
        val exp = v.findViewById<View>(R.id.expandedLayout)
        tvLog = v.findViewById(R.id.tvLog)

        v.findViewById<View>(R.id.btnToggle).setOnClickListener {
            if (ScreenCaptureService.getInstance() == null) {
                addLog("⚠️ Xin quyền màn hình...")
                startActivity(Intent(this, ScreenCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                isExpanded = !isExpanded
                exp.visibility = if (isExpanded) View.VISIBLE else View.GONE
                if(isExpanded) showInitialStatus()
            }
        }

        v.findViewById<View>(R.id.btnHide)?.setOnClickListener {
            isExpanded=false
            exp.visibility=View.GONE
        }

        v.findViewById<Button>(R.id.btnPlayPause)?.setOnClickListener {
            if(isBotRunning) stopBotProcess() else startBotReal()
        }

        v.findViewById<Button>(R.id.btnConfigPos)?.setOnClickListener {
            showPositionConfigDialog()
        }

        v.findViewById<Button>(R.id.btnSettings)?.setOnClickListener {
            showSettingsDialog()
        }

        v.findViewById<Button>(R.id.btnRecord)?.setOnClickListener {
            floatingView?.visibility = View.GONE
            recordingController.startRecording { path: String?, count: Int ->
                floatingView?.visibility = View.VISIBLE
                if (path != null) {
                    AutoService.getInstance()?.updateAttackScripts(listOf(path))
                    val fileName = File(path).name
                    v.findViewById<TextView>(R.id.tvScriptName)?.text = fileName
                    addLog("🎥 Ghi: $count thao tác")
                    addLog("✅ Lưu: $fileName")
                } else {
                    addLog("⚠️ Đã hủy")
                }
            }
        }

        v.findViewById<Button>(R.id.btnSelectScript)?.setOnClickListener {
            showScriptSelectionDialog()
        }

        v.findViewById<Button>(R.id.btnTestAttack)?.setOnClickListener {
            testSelectedAttackScript()
        }
    }

    /**
     * ⭐ HIỂN THỊ TRẠNG THÁI BAN ĐẦU
     * - Chỉ in ra độ phân giải
     * - In ra "Đã set mặc định theo 2400x1080"
     * - Nếu khác 2400x1080 thì cảnh báo cần tự gán lại
     */
    private fun showInitialStatus() {
        val res = CoordinateManager.getGameResolution(this)

        // 1. In ra độ phân giải đã lấy được
        addLog("📱 Độ phân giải: ${res.x}x${res.y}")

        // 2. Thông báo đã set mặc định
        addLog("✅ Đã set mặc định theo 2400x1080")

        // 3. Kiểm tra nếu khác 2400x1080 thì cảnh báo
        if (res.x != 2400 || res.y != 1080) {
            addLog("⚠️ Cần tự gán lại các nút cho ${res.x}x${res.y}")
        }
    }

    private fun startBotReal() {
        val auto = AutoService.getInstance()
        if (auto!=null) {
            auto.reloadSettings()
            isBotRunning = true
            floatingView?.findViewById<Button>(R.id.btnPlayPause)?.text="⏸"
            floatingView?.findViewById<Button>(R.id.btnPlayPause)?.backgroundTintList=ColorStateList.valueOf(Color.parseColor("#F44336"))
            isExpanded=false
            floatingView?.findViewById<View>(R.id.expandedLayout)?.visibility=View.GONE
            addLog("▶️ Đang chạy...")
            auto.startBot({ addLog(it) }, { ScreenCaptureService.getInstance()?.captureScreen() })
        } else addLog("❌ Service chưa sẵn sàng!")
    }

    private fun stopBotProcess() {
        AutoService.getInstance()?.stopBot { addLog(it) }
        isBotRunning = false
        floatingView?.findViewById<Button>(R.id.btnPlayPause)?.text="▶"
        floatingView?.findViewById<Button>(R.id.btnPlayPause)?.backgroundTintList=ColorStateList.valueOf(Color.parseColor("#4CAF50"))
        addLog("⏹️ Đã dừng")
    }

    private fun showPositionConfigDialog() {
        floatingView?.visibility = View.GONE

        val opts = arrayOf(
            "1. Nút Tấn công",
            "2. Nút Tìm trận",
            "3. Nút Xác nhận tấn công",
            "4. Nút Next",
            "5. Nút End Battle",
            "6. Nút OK",
            "7. Nút Về nhà",
            "8. Nút Upgrade Menu",
            "9. Nút Wall (Vàng)",
            "10. Nút Wall (Dầu)",
            "11. Confirm Wall",
            "🔄 RESET TẤT CẢ VỀ MẶC ĐỊNH"
        )

        val keys = arrayOf(
            CoordinateManager.KEY_BTN_ATTACK,
            CoordinateManager.KEY_BTN_FIND_MATCH,
            CoordinateManager.KEY_BTN_DEPLOY_ATTACK,
            CoordinateManager.KEY_BTN_NEXT,
            CoordinateManager.KEY_BTN_END_BATTLE,
            CoordinateManager.KEY_BTN_OK_RESULT,
            CoordinateManager.KEY_BTN_RETURN_HOME,
            CoordinateManager.KEY_BTN_UPGRADE_MENU,
            CoordinateManager.KEY_BTN_UPGRADE_WALL_GOLD,
            CoordinateManager.KEY_BTN_UPGRADE_WALL_ELIXIR,
            CoordinateManager.KEY_BTN_CONFIRM_WALL_UPGRADE
        )

        val d = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Chọn nút")
            .setItems(opts) { _, i ->
                if (i == opts.size - 1) {
                    showResetConfirmDialog()
                    return@setItems
                }

                try {
                    targetController.showTarget(
                        keys[i],
                        opts[i],
                        onSaved = {
                            floatingView?.visibility = View.VISIBLE
                            addLog("✅ Đã lưu: ${opts[i]}")
                        },
                        onError = {
                            Timber.e("Target overlay failed")
                            floatingView?.visibility = View.VISIBLE
                            Toast.makeText(this, "Lỗi hiển thị target", Toast.LENGTH_SHORT).show()
                        }
                    )
                } catch (e: Exception) {
                    Timber.e(e, "Lỗi showTarget")
                    floatingView?.visibility = View.VISIBLE
                    Toast.makeText(this, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
            .setOnCancelListener { floatingView?.visibility = View.VISIBLE }
            .create()

        if (Build.VERSION.SDK_INT >= 26) {
            d.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } else {
            d.window?.setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT)
        }
        d.show()
    }

    private fun showResetConfirmDialog() {
        val d = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("⚠️ Xác nhận Reset")
            .setMessage("Reset TẤT CẢ về 2400x1080?\n\nTọa độ tự config sẽ bị XÓA!")
            .setPositiveButton("Reset") { _, _ ->
                CoordinateManager.resetAllToDefault(this)
                Toast.makeText(this, "✅ Đã reset!", Toast.LENGTH_SHORT).show()
                floatingView?.visibility = View.VISIBLE
                addLog("✅ Đã reset về mặc định")
            }
            .setNegativeButton("Hủy") { _, _ ->
                floatingView?.visibility = View.VISIBLE
            }
            .setOnCancelListener { floatingView?.visibility = View.VISIBLE }
            .create()

        if (Build.VERSION.SDK_INT >= 26) {
            d.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } else {
            d.window?.setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT)
        }
        d.show()
    }

    private fun showScriptSelectionDialog() {
        floatingView?.visibility = View.GONE
        val dir = File(filesDir, "attack_recordings")
        if (!dir.exists()) dir.mkdirs()
        val files = dir.listFiles { _, name -> name.endsWith(".json") }
        if (files.isNullOrEmpty()) {
            Toast.makeText(this, "Chưa có kịch bản!", Toast.LENGTH_SHORT).show()
            floatingView?.visibility = View.VISIBLE
            return
        }
        val fileNames = files.map { it.name }.toTypedArray()
        val filePaths = files.map { it.absolutePath }
        val dialog = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Chọn Kịch Bản")
            .setItems(fileNames) { _, which ->
                AutoService.getInstance()?.updateAttackScripts(listOf(filePaths[which]))
                floatingView?.findViewById<TextView>(R.id.tvScriptName)?.text = fileNames[which]
                addLog("📂 Chọn: ${fileNames[which]}")
                floatingView?.visibility = View.VISIBLE
            }
            .setOnCancelListener { floatingView?.visibility = View.VISIBLE }
            .create()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } else {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT)
        }
        dialog.show()
    }

    private fun testSelectedAttackScript() {
        val scriptName = floatingView?.findViewById<TextView>(R.id.tvScriptName)?.text?.toString()
        if (scriptName.isNullOrEmpty() || scriptName == "Chưa chọn kịch bản") {
            Toast.makeText(this, "⚠️ Chọn kịch bản trước!", Toast.LENGTH_SHORT).show()
            return
        }
        val dir = File(filesDir, "attack_recordings")
        val file = dir.listFiles()?.find { it.name == scriptName } ?: return

        addLog("🎬 Test: $scriptName")
        serviceScope.launch {
            AutoService.getInstance()?.testAttackScript(file.absolutePath) { addLog(it) }
        }
    }

    private fun showSettingsDialog() {
        floatingView?.visibility = View.GONE
        val dialogView = LayoutInflater.from(this).inflate(R.layout.layout_settings_dialog, null)
        val current = SettingsManager.loadSettings(this)

        val etApiKey = dialogView.findViewById<EditText>(R.id.etApiKey)
        val etGold = dialogView.findViewById<EditText>(R.id.etGoldThreshold)
        val etElixir = dialogView.findViewById<EditText>(R.id.etElixirThreshold)
        val etDuration = dialogView.findViewById<EditText>(R.id.etAttackDuration)
        val etUpGold = dialogView.findViewById<EditText>(R.id.etUpgradeGold)
        val etUpElixir = dialogView.findViewById<EditText>(R.id.etUpgradeElixir)
        val etMatches = dialogView.findViewById<EditText>(R.id.etMatches)
        val cbWall = dialogView.findViewById<CheckBox>(R.id.cbEnableWall)
        val cbLoopAttack = dialogView.findViewById<CheckBox>(R.id.cbLoopAttack)

        etApiKey.setText(current.apiKey)
        etGold.setText(current.goldThreshold.toString())
        etElixir.setText(current.elixirThreshold.toString())
        etDuration.setText(current.attackDuration.toString())
        etUpGold.setText(current.upgradeGold.toString())
        etUpElixir.setText(current.upgradeElixir.toString())
        etMatches.setText(current.matchesBeforeUpgrade.toString())
        cbWall.isChecked = current.enableWall
        cbLoopAttack.isChecked = current.enableLoopAttack

        val dialog = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setView(dialogView)
            .setCancelable(false)
            .create()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } else {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT)
        }

        dialogView.findViewById<Button>(R.id.btnSave).setOnClickListener {
            SettingsManager.saveSettings(
                this,
                etApiKey.text.toString().trim(),
                etGold.text.toString().toIntOrNull() ?: 0,
                etElixir.text.toString().toIntOrNull() ?: 0,
                etUpGold.text.toString().toIntOrNull() ?: 0,
                etUpElixir.text.toString().toIntOrNull() ?: 0,
                etDuration.text.toString().toIntOrNull() ?: 60,
                etMatches.text.toString().toIntOrNull() ?: 3,
                cbWall.isChecked,
                cbLoopAttack.isChecked
            )
            AutoService.getInstance()?.reloadSettings()
            addLog("💾 Đã lưu cấu hình")
            dialog.dismiss()
            floatingView?.visibility = View.VISIBLE
        }

        dialogView.findViewById<Button>(R.id.btnCancel).setOnClickListener {
            dialog.dismiss()
            floatingView?.visibility = View.VISIBLE
        }

        dialog.show()
    }

    private fun addLog(msg: String) {
        serviceScope.launch {
            logLines.add(msg)
            if(logLines.size>20) logLines.removeAt(0)
            tvLog?.text=logLines.joinToString("\n")
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDraggable() {
        val btn=floatingView?.findViewById<View>(R.id.btnToggle)?:return
        var iX=0;var iY=0;var iTX=0f;var iTY=0f
        btn.setOnTouchListener { v,e->
            when(e.action){
                MotionEvent.ACTION_DOWN->{iX=params!!.x;iY=params!!.y;iTX=e.rawX;iTY=e.rawY;true}
                MotionEvent.ACTION_UP->{if(Math.abs(e.rawX-iTX)<10 && Math.abs(e.rawY-iTY)<10) v.performClick();true}
                MotionEvent.ACTION_MOVE->{params!!.x=iX+(e.rawX-iTX).toInt();params!!.y=iY+(e.rawY-iTY).toInt();windowManager?.updateViewLayout(floatingView,params);true}
                else->false
            }
        }
    }

    private fun createNotification(): Notification {
        val id="float_svc"
        if(Build.VERSION.SDK_INT>=26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(id,"Bot",NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(this,id)
            .setContentTitle("COC Bot")
            .setSmallIcon(R.mipmap.ic_launcher)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(permissionReceiver)
        if(floatingView!=null) windowManager?.removeView(floatingView)
        targetController.removeTarget()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}