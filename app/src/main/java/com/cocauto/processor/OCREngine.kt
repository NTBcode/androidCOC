package com.cocauto.processor

import android.content.Context
import android.graphics.Point
import com.googlecode.tesseract.android.TessBaseAPI
import org.opencv.core.Mat
import org.opencv.core.Rect
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream

class OCREngine(private val context: Context) {

    private var tessBaseAPI: TessBaseAPI? = null
    private val imageProcessor = ImageProcessor()

    init {
        initTesseract()
    }

    private fun initTesseract() {
        try {
            val tessDataPath = context.filesDir.absolutePath
            val tessDir = File(tessDataPath, "tessdata")
            if (!tessDir.exists()) tessDir.mkdirs()

            val trainedDataFile = File(tessDir, "eng.traineddata")
            if (!trainedDataFile.exists()) {
                context.assets.open("tessdata/eng.traineddata").use { input ->
                    FileOutputStream(trainedDataFile).use { output -> input.copyTo(output) }
                }
            }

            tessBaseAPI = TessBaseAPI().apply {
                init(tessDataPath, "eng")
                // Cấu hình mặc định để đọc chữ cái
                setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789")
            }
        } catch (e: Exception) {
            Timber.e(e, "Tesseract init failed")
        }
    }

    /**
     * TÌM CHỮ TRONG VÙNG CHỈ ĐỊNH (Dùng để tìm chữ "Wall")
     */
    fun findTextInRegion(screen: Mat, searchText: String, searchRegion: Rect? = null): Point? {
        try {
            val roi = if (searchRegion != null) {
                imageProcessor.cropROI(screen, searchRegion)
            } else {
                screen.clone()
            }

            // Xử lý ảnh để làm nổi bật chữ trắng
            val processed = imageProcessor.processWhiteText(roi)
            val bitmap = imageProcessor.matToBitmap(processed)

            // Cấu hình Tesseract
            tessBaseAPI?.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
            tessBaseAPI?.setImage(bitmap)

            val detectedText = tessBaseAPI?.utF8Text ?: ""

            // Release memory
            if (searchRegion != null) roi.release()
            processed.release()

            if (detectedText.contains(searchText, ignoreCase = true)) {
                // Trả về tâm của vùng tìm thấy
                val centerX = if (searchRegion != null) searchRegion.x + searchRegion.width / 2 else screen.cols() / 2
                val centerY = if (searchRegion != null) searchRegion.y + searchRegion.height / 2 else screen.rows() / 2

                Timber.d("Found '$searchText' at ($centerX, $centerY)")
                return Point(centerX, centerY)
            }
            return null

        } catch (e: Exception) {
            Timber.e(e, "Find text error")
            return null
        }
    }

    fun release() {
        tessBaseAPI?.end()
    }
}

// Data class giữ lại để tránh lỗi tham chiếu nếu có file khác dùng,
// dù Gemini trả về ResourceData riêng cũng được.
data class ResourceData(val gold: Int, val elixir: Int)