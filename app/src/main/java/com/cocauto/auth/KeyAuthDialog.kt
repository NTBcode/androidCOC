package com.cocauto.auth

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.cocauto.R
import kotlinx.coroutines.*

class KeyAuthDialog(
    private val context: Context,
    private val onKeyValidated: (String, String) -> Unit, // (key, expiredAt)
    private val onCancel: () -> Unit
) {

    private var dialog: Dialog? = null
    private lateinit var etKey: EditText
    private lateinit var btnCheck: Button
    private lateinit var tvStatus: TextView
    private var currentAttempts = 0
    private val maxAttempts = 5

    fun show() {
        dialog = Dialog(context).apply {
            setContentView(R.layout.dialog_key_auth)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setCancelable(false)

            etKey = findViewById(R.id.etKeyInput)
            btnCheck = findViewById(R.id.btnCheckKey)
            tvStatus = findViewById(R.id.tvKeyStatus)
            val btnCancel = findViewById<Button>(R.id.btnCancelKey)

            btnCheck.setOnClickListener {
                val key = etKey.text.toString().trim()
                if (key.isEmpty()) {
                    tvStatus.text = "Vui lòng nhập Key"
                    tvStatus.setTextColor(Color.parseColor("#FF3B30"))
                    return@setOnClickListener
                }
                checkKey(key)
            }

            btnCancel.setOnClickListener {
                dismiss()
                onCancel()
            }

            show()
        }
    }

    private fun checkKey(key: String) {
        tvStatus.text = "Đang xác thực..."
        tvStatus.setTextColor(Color.parseColor("#007AFF"))
        btnCheck.isEnabled = false
        btnCheck.text = "Đang xác thực..."

        CoroutineScope(Dispatchers.Main).launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    KeyValidator.validateKey(context, key)
                }

                if (result.success) {
                    tvStatus.text = "Thành công! Đang chuyển hướng..."
                    tvStatus.setTextColor(Color.parseColor("#28C840"))
                    btnCheck.text = "Thành công"

                    // Lưu key vào SharedPreferences
                    KeyStorage.saveKey(context, key)

                    delay(800)
                    dialog?.dismiss()
                    onKeyValidated(key, result.expiredAt ?: "")
                } else {
                    currentAttempts++
                    tvStatus.text = result.message
                    tvStatus.setTextColor(Color.parseColor("#FF3B30"))
                    btnCheck.isEnabled = true
                    btnCheck.text = "Xác thực Key"

                    if (currentAttempts >= maxAttempts) {
                        tvStatus.text = "Đã hết lượt thử! Vui lòng thoát và thử lại."
                        btnCheck.isEnabled = false
                    }
                }
            } catch (e: Exception) {
                tvStatus.text = "Lỗi: ${e.message}"
                tvStatus.setTextColor(Color.parseColor("#FF3B30"))
                btnCheck.isEnabled = true
                btnCheck.text = "Xác thực Key"
            }
        }
    }

    fun dismiss() {
        dialog?.dismiss()
    }
}