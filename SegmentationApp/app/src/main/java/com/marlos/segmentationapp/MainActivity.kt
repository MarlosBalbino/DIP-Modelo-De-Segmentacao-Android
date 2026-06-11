package com.marlos.segmentationapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var btnGallery: Button
    private lateinit var btnProcess: Button

    private lateinit var tfliteHelper: TFLiteHelper
    private var selectedBitmap: Bitmap? = null

    // Registra o contrato nativo do Android para abrir a galeria buscando imagens
    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            loadBitmapFromUri(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Vincula os elementos do XML ao Kotlin
        imageView = findViewById(R.id.imageView)
        btnGallery = findViewById(R.id.btnGallery)
        btnProcess = findViewById(R.id.btnProcess)

        // Instancia o motor de IA
        tfliteHelper = TFLiteHelper(this)

        // Ação do Botão 1: Abrir Galeria
        btnGallery.setOnClickListener {
            galleryLauncher.launch("image/*")
        }

        // Ação do Botão 2: Processar a Inteligência Artificial
        btnProcess.setOnClickListener {
            if (selectedBitmap == null) {
                Toast.makeText(this, "Selecione uma imagem da galeria primeiro!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Desabilita o botão para evitar cliques múltiplos acidentais
            // btnProcess.isEnabled = false

            // Executa a inferência
            val maskBitmap = tfliteHelper.segment(selectedBitmap!!)

            if (maskBitmap != null) {
                // Sobrepõe a máscara na imagem original e atualiza a interface
                val finalImage = overlayBitmaps(selectedBitmap!!, maskBitmap)
                imageView.setImageBitmap(finalImage)
            } else {
                Toast.makeText(this, "Erro ao processar imagem", Toast.LENGTH_SHORT).show()
            }
        }
    }


    // Converte a URI selecionada na galeria em um objeto Bitmap
    private fun loadBitmapFromUri(uri: Uri) {
        selectedBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(contentResolver, uri)
            // Usa .copy para garantir que o Bitmap seja mutável
            ImageDecoder.decodeBitmap(source).copy(Bitmap.Config.ARGB_8888, true)
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(contentResolver, uri).copy(Bitmap.Config.ARGB_8888, true)
        }
        imageView.setImageBitmap(selectedBitmap)
    }


    // Pega a imagem original e "pinta" a máscara vermelha/verde por cima dela
    private fun overlayBitmaps(original: Bitmap, mask: Bitmap): Bitmap {
        // Cria uma tela em branco com as exatas proporções da imagem original da galeria
        val result = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        // 1. Desenha a foto da galeria no fundo
        canvas.drawBitmap(original, 0f, 0f, null)

        // 2. Redimensiona a máscara (fornecida pelo TFLite com 256x256)
        // estica/encolhe até o tamanho exato da foto original
        val scaledMask = Bitmap.createScaledBitmap(mask, original.width, original.height, true)

        // 3. Desenha a máscara colorida com as transparências já configuradas por cima de tudo
        canvas.drawBitmap(scaledMask, 0f, 0f, null)

        return result
    }

    // Libera o motor em C++ da memória do celular quando o app for fechado
    override fun onDestroy() {
        tfliteHelper.close()
        super.onDestroy()
    }
}