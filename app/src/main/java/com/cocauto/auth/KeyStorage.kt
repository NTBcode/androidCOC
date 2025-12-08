package com.cocauto.auth

import android.content.Context
import android.content.SharedPreferences

object KeyStorage {

    private const val PREF_NAME = "key_auth_prefs"
    private const val KEY_LICENSE = "license_key"
    private const val KEY_EXPIRED_AT = "expired_at"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Lưu key vào SharedPreferences
     */
    fun saveKey(context: Context, key: String, expiredAt: String = "") {
        getPrefs(context).edit().apply {
            putString(KEY_LICENSE, key)
            putString(KEY_EXPIRED_AT, expiredAt)
            apply()
        }
    }

    /**
     * Lấy key đã lưu
     */
    fun getKey(context: Context): String {
        return getPrefs(context).getString(KEY_LICENSE, "") ?: ""
    }

    /**
     * Lấy ngày hết hạn
     */
    fun getExpiredAt(context: Context): String {
        return getPrefs(context).getString(KEY_EXPIRED_AT, "") ?: ""
    }

    /**
     * Xóa key
     */
    fun clearKey(context: Context) {
        getPrefs(context).edit().clear().apply()
    }

    /**
     * Kiểm tra có key đã lưu không
     */
    fun hasKey(context: Context): Boolean {
        return getKey(context).isNotEmpty()
    }
}