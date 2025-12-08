package com.cocauto.service



import android.graphics.Bitmap

// --- ĐÃ XÓA DÒNG IMPORT LỖI TẠI ĐÂY (com.cocauto.processor.ResourceData) ---

import com.google.ai.client.generativeai.GenerativeModel

import com.google.ai.client.generativeai.type.content

import com.google.ai.client.generativeai.type.generationConfig

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.withContext

import org.json.JSONObject

import timber.log.Timber



class GeminiVisionService(private val apiKey: String) {



    // DANH SÁCH MODEL CHUẨN TỪ TÀI KHOẢN CỦA BẠN

    // Ưu tiên dòng Flash 2.0 (Nhanh & Hỗ trợ Vision tốt)

    private val candidateModels = listOf(

        "gemini-2.0-flash",          // Model ưu tiên số 1

        "gemini-2.0-flash-001",      // Bản ổn định

        "gemini-2.5-flash",          // Bản mới hơn (nếu có)

        "gemini-flash-latest",       // Alias chung

        "gemini-pro-latest"          // Fallback cuối cùng

    )



    companion object {

        var workingModelName: String? = null

    }



    /**

     * Tự động dò tìm model hoạt động

     */

    suspend fun testApiKey(): Boolean = withContext(Dispatchers.IO) {

        if (workingModelName != null) {

            if (tryModel(workingModelName!!)) return@withContext true

        }



        Timber.d("Đang dò tìm model phù hợp...")



        for (modelName in candidateModels) {

            Timber.d("Thử model: $modelName")

            if (tryModel(modelName)) {

                workingModelName = modelName

                Timber.d("✅ Đã chốt model: $modelName")

                return@withContext true

            }

        }



        Timber.e("❌ Không tìm thấy model nào hoạt động!")

        return@withContext false

    }



    private suspend fun tryModel(modelName: String): Boolean {

        return try {

            val model = GenerativeModel(modelName = modelName, apiKey = apiKey)

            val response = model.generateContent("Hello")

            !response.text.isNullOrEmpty()

        } catch (e: Throwable) {

            Timber.w("Model $modelName lỗi: ${e.message}")

            false

        }

    }



    suspend fun analyzeScreenshot(bitmap: Bitmap): GeminiResult? = withContext(Dispatchers.IO) {

        // Mặc định dùng gemini-2.0-flash nếu chưa dò được

        val modelName = workingModelName ?: "gemini-2.0-flash"



        try {

            // Các model 2.0+ đều hỗ trợ JSON Mode rất tốt

            val config = generationConfig {

                responseMimeType = "application/json"

            }



            val model = GenerativeModel(

                modelName = modelName,

                apiKey = apiKey,

                generationConfig = config

            )



            val prompt = """

                Analyze this screenshot to extract Gold and Elixir values.

                

                Step 1: Identify the View Type.

                - If you see "Available Loot" text on the top-left side, it is "enemy".

                - If you see your own village with resource counters in the top-right corner, it is "home".

                

                Step 2: Extract Resources based on the View Type.

                - CASE "home": Look at the TOP-RIGHT corner of the image. Read the current Gold (yellow coin icon) and Elixir (purple drop icon) values.

                - CASE "enemy": Look at the TOP-LEFT area, specifically underneath the text "Available Loot". Read the Gold and Elixir values listed there.

                

                Step 3: Return JSON.

                {

                  "type": "home" or "enemy" or "unknown",

                  "gold": 12345 (integer),

                  "elixir": 67890 (integer)

                }

            """.trimIndent()



            val response = model.generateContent(

                content {

                    image(bitmap)

                    text(prompt)

                }

            )



            var text = response.text?.trim() ?: ""

            // Làm sạch markdown nếu có

            if (text.startsWith("```")) {

                text = text.replace("```json", "").replace("```", "").trim()

            }



            if (text.isNotEmpty()) {

                val json = JSONObject(text)

                return@withContext GeminiResult(

                    json.optString("type", "unknown"),

                    ResourceData(json.optInt("gold", 0), json.optInt("elixir", 0))

                )

            }

            return@withContext null



        } catch (e: Throwable) {

            Timber.e("Vision Error ($modelName): ${e.message}")

            return@withContext null

        }

    }

}



// --- GIỮ LẠI CÁC CLASS NÀY Ở ĐÂY ĐỂ TRÁNH LỖI UNRESOLVED REFERENCE ---

data class GeminiResult(val type: String, val resources: ResourceData)

data class ResourceData(val gold: Int, val elixir: Int)