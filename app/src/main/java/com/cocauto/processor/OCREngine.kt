package com.cocauto.processor

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import org.opencv.core.Mat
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
                // Chỉ nhận diện ký tự chữ cái và số
                setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789")
            }
        } catch (e: Exception) {
            Timber.e(e, "Tesseract init failed")
        }
    }

    /**
     * Hàm tìm Text và trả về OpenCV Rect (x, y, width, height)
     * Dùng để tìm chữ "wall" để click vào tâm
     */
    fun findTextRect(screen: Mat, searchText: String, searchRegion: org.opencv.core.Rect? = null): org.opencv.core.Rect? {
        // Đảm bảo roiMat luôn được khởi tạo
        val roiMat: Mat = if (searchRegion != null) {
            imageProcessor.cropROI(screen, searchRegion) ?: screen.clone()
        } else {
            screen.clone()
        }

        try {
            val processedMat = imageProcessor.processWhiteText(roiMat)
            val bitmap = imageProcessor.matToBitmap(processedMat)
            processedMat.release()

            tessBaseAPI?.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
            tessBaseAPI?.setImage(bitmap)
            tessBaseAPI?.utF8Text

            val iterator = tessBaseAPI?.resultIterator
            iterator?.begin()

            if (iterator != null) {
                do {
                    val text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    if (text != null && text.contains(searchText, ignoreCase = true)) {

                        // Lấy Box (IntArray: [left, top, right, bottom])
                        val boxArr: IntArray? = iterator.getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_WORD)

                        if (boxArr != null && boxArr.size >= 4) {
                            val left = boxArr[0]
                            val top = boxArr[1]
                            val right = boxArr[2]
                            val bottom = boxArr[3]

                            val width = right - left
                            val height = bottom - top

                            val regionX = searchRegion?.x ?: 0
                            val regionY = searchRegion?.y ?: 0

                            val absX = left + regionX
                            val absY = top + regionY

                            // Trả về Rect của OpenCV
                            val resultRect = org.opencv.core.Rect(absX, absY, width, height)

                            Timber.d("✅ OCR Found '$text' at $resultRect")
                            return resultRect
                        }
                    }
                } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
            }
            return null

        } catch (e: Exception) {
            Timber.e(e, "findTextRect error")
            return null
        } finally {
            roiMat.release()
        }
    }

    fun release() {
        tessBaseAPI?.end()
    }
}