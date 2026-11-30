package com.rutalista.app.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.rutalista.app.data.model.PedidoExtraido

class LocalOcrApi {
    fun extraerPedidos(context: Context, uri: Uri): ResultadoOcr {
        val imagen = InputImage.fromFilePath(context, uri)
        return reconocer(imagen)
    }

    fun extraerPedidos(bitmap: Bitmap): ResultadoOcr {
        return reconocer(InputImage.fromBitmap(bitmap, 0))
    }

    private fun reconocer(imagen: InputImage): ResultadoOcr {
        val reconocedor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val texto = Tasks.await(reconocedor.process(imagen)).text
            PedidoOcrParser.parsear(texto)
        } finally {
            reconocedor.close()
        }
    }
}

data class ResultadoOcr(
    val pedidos: List<PedidoExtraido>,
    val advertencia: String? = null
)
