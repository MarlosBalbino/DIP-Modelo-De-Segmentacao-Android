package com.marlos.segmentationapp

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TFLiteHelper(context: Context) {

    private var interpreter: Interpreter? = null

    init {

        val modelBuffer = loadModelFile(context, "unet_model.tflite")
        val options = Interpreter.Options().apply {
            setNumThreads(4)
        }
        interpreter = Interpreter(modelBuffer, options)
    }

    private fun loadModelFile(context: Context, modelName: String): MappedByteBuffer {
        val fileDescriptor = context.assets.openFd(modelName)
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val startOffset = fileDescriptor.startOffset
        val declaredLength = fileDescriptor.declaredLength

        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }


    // Libera o motor em C++ da memória quando a tela do app for fechada.
    fun close() {
        interpreter?.close()
        interpreter = null
    }

    fun segment(inputBitmap: Bitmap): Bitmap? {
        if (interpreter == null) return null

        val imageSize = 256
        val numClasses = 3

        // Forçar a entrada da U-Net para 256x256 (tamanho utilizado no treinamento)
        val resizedBitmap = Bitmap.createScaledBitmap(inputBitmap, imageSize, imageSize, true)

        // Pré-processamento (De Bitmap para Matriz Float NHWC)
        // Alocação de memória: 1 imagem * 256 alt * 256 larg * 3 canais RGB * 4 bytes (tamanho de um Float)
        val inputBuffer = ByteBuffer.allocateDirect(1 * imageSize * imageSize * 3 * 4)
        inputBuffer.order(ByteOrder.nativeOrder())

        val intValues = IntArray(imageSize * imageSize)
        resizedBitmap.getPixels(intValues, 0, resizedBitmap.width, 0, 0, resizedBitmap.width, resizedBitmap.height)

        for (pixelValue in intValues) {
            // Extrair as cores RGB e normalizar de 0..255 para 0.0..1.0 (Padrão esperado pelo PyTorch)
            val r = ((pixelValue shr 16) and 0xFF) / 255.0f
            val g = ((pixelValue shr 8) and 0xFF) / 255.0f
            val b = (pixelValue and 0xFF) / 255.0f

            inputBuffer.putFloat(r)
            inputBuffer.putFloat(g)
            inputBuffer.putFloat(b)
        }

        // Buffer de Saída
        // O modelo devolverá a matriz [1, 256, 256, 3] (Graças à inversão do Nobuco para Android)
        val outputBuffer = ByteBuffer.allocateDirect(1 * imageSize * imageSize * numClasses * 4)
        outputBuffer.order(ByteOrder.nativeOrder())

        // Inferência
        interpreter?.run(inputBuffer, outputBuffer)

        // Pós-processamento (De Matriz Float NHWC para Bitmap)
        outputBuffer.rewind() // Retorna o ponteiro de leitura para o início do buffer
        val outputBitmap = Bitmap.createBitmap(imageSize, imageSize, Bitmap.Config.ARGB_8888)

        for (y in 0 until imageSize) {
            for (x in 0 until imageSize) {
                // Lê os "logits" (pontuações) das 3 classes para o pixel atual
                val class0 = outputBuffer.float
                val class1 = outputBuffer.float
                val class2 = outputBuffer.float

                // Função ArgMax: Descobre qual classe teve a maior pontuação
                val maxClass = if (class0 > class1 && class0 > class2) 0
                else if (class1 > class0 && class1 > class2) 1
                else 2

                // Mapeia a classe vencedora para uma cor visual na tela
                val pixelColor = when (maxClass) {
                    0 -> Color.TRANSPARENT
                    1 -> Color.argb(40, 255, 0, 0) // Classe 1: Vermelho com 50% de transparência
                    2 -> Color.argb(128, 0, 255, 0) // Classe 2: Verde com 50% de transparência
                    else -> Color.TRANSPARENT
                }
                outputBitmap.setPixel(x, y, pixelColor)
            }
        }

        return outputBitmap
    }
}