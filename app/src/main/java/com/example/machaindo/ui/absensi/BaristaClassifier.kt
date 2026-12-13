package com.example.machaindo.ui.absensi

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class BaristaClassifier(context: Context) {
    private var interpreter: Interpreter? = null
    private var labels: List<String> = emptyList()
    private val imageSizeX = 224
    private val imageSizeY = 224

    init {
        try {
            val fileDescriptor = context.assets.openFd("model_unquant.tflite")
            val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
            val fileChannel = inputStream.channel
            val startOffset = fileDescriptor.startOffset
            val declaredLength = fileDescriptor.declaredLength
            val mappedByteBuffer = fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)

            val options = Interpreter.Options()
            interpreter = Interpreter(mappedByteBuffer, options)

            val labelsInput = context.assets.open("labels.txt")
            val reader = BufferedReader(InputStreamReader(labelsInput))
            labels = reader.readLines().map { line ->
                val parts = line.trim().split(Regex("\\s+"), 2)
                if (parts.size > 1) parts[1] else parts[0]
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    data class Recognition(val label: String, val confidence: Float)

    fun classify(bitmap: Bitmap): Recognition? {
        val interp = interpreter ?: return null
        if (labels.isEmpty()) return null

        val resizedBitmap = Bitmap.createScaledBitmap(bitmap, imageSizeX, imageSizeY, true)
        val byteBuffer = ByteBuffer.allocateDirect(4 * 1 * imageSizeX * imageSizeY * 3)
        byteBuffer.order(ByteOrder.nativeOrder())

        val intValues = IntArray(imageSizeX * imageSizeY)
        resizedBitmap.getPixels(intValues, 0, resizedBitmap.width, 0, 0, resizedBitmap.width, resizedBitmap.height)

        var pixel = 0
        for (i in 0 until imageSizeX) {
            for (j in 0 until imageSizeY) {
                val valPixel = intValues[pixel++]
                // Normalisasi [0, 1] untuk model unquant
                byteBuffer.putFloat(((valPixel shr 16) and 0xFF) / 255.0f)
                byteBuffer.putFloat(((valPixel shr 8) and 0xFF) / 255.0f)
                byteBuffer.putFloat((valPixel and 0xFF) / 255.0f)
            }
        }

        val outputBuffer = Array(1) { FloatArray(labels.size) }
        interp.run(byteBuffer, outputBuffer)

        val results = outputBuffer[0]
        var maxConfidence = -1f
        var maxIndex = -1
        for (i in results.indices) {
            if (results[i] > maxConfidence) {
                maxConfidence = results[i]
                maxIndex = i
            }
        }

        if (maxIndex != -1 && maxIndex < labels.size) {
            return Recognition(labels[maxIndex], maxConfidence)
        }
        return null
    }

    fun close() {
        interpreter?.close()
        interpreter = null
    }
}
