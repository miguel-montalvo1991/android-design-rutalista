package com.rutalista.app.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.content.Context
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.rutalista.app.BuildConfig
import com.rutalista.app.data.model.PedidoExtraido
import java.io.ByteArrayOutputStream
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject

class GeminiApi(
    private val client: OkHttpClient = OkHttpClient()
) {
    fun extraerPedidos(context: Context, uri: Uri): List<PedidoExtraido> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("No se pudo abrir la imagen seleccionada.")
        // Con inJustDecodeBounds, decodeStream devuelve null a propósito y rellena outWidth/outHeight.
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("El archivo no es una imagen válida.")

        var sample = 1
        while (bounds.outWidth / sample > MAX_SIDE || bounds.outHeight / sample > MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("No se pudo procesar la imagen.")
        return try { generar(bitmap) } finally { bitmap.recycle() }
    }

    fun extraerPedidos(bitmap: Bitmap): List<PedidoExtraido> = generar(bitmap)

    private fun generar(bitmap: Bitmap): List<PedidoExtraido> {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) throw IOException("Configura GEMINI_API_KEY en local.properties y sincroniza Gradle.")

        val jpeg = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        }
        val prompt = """Lee la nota de pedidos de la imagen. Devuelve únicamente un JSON válido con esta forma: {"pedidos":[{"nombre":"","direccion":"","telefono":"","notas":""}]}. Extrae un objeto por pedido. No inventes datos: deja vacío lo que no sea legible. Conserva las notas relevantes de entrega."""
        val schema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().put("pedidos", JSONObject()
                .put("type", "ARRAY")
                .put("items", JSONObject().put("type", "OBJECT")
                    .put("properties", JSONObject()
                        .put("nombre", JSONObject().put("type", "STRING"))
                        .put("direccion", JSONObject().put("type", "STRING"))
                        .put("telefono", JSONObject().put("type", "STRING"))
                        .put("notas", JSONObject().put("type", "STRING")))
                    .put("required", org.json.JSONArray(listOf("nombre", "direccion", "telefono", "notas"))))))
            put("required", org.json.JSONArray(listOf("pedidos")))
        }
        val payload = JSONObject().apply {
            put("contents", org.json.JSONArray().put(JSONObject().put("parts", org.json.JSONArray()
                .put(JSONObject().put("text", prompt))
                .put(JSONObject().put("inline_data", JSONObject()
                    .put("mime_type", "image/jpeg")
                    .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP)))))))
            put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseSchema", schema))
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"
        val request = Request.Builder().url(url).header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        val (statusCode, body) = enviarConReintentos(request)
        if (statusCode !in 200..299) {
            throw GeminiApiException(statusCode, mensajeError(statusCode, body))
        }
            val text = JSONObject(body).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            val type = object : TypeToken<List<PedidoExtraido>>() {}.type
            val pedidos = Gson().fromJson<List<PedidoExtraido>>(JSONObject(text).getJSONArray("pedidos").toString(), type)
            if (pedidos.isEmpty()) throw IOException("No se encontraron pedidos legibles en la imagen.")
            return pedidos
    }

    private fun enviarConReintentos(request: Request): Pair<Int, String> {
        var reintento = 0
        while (true) {
            val resultado = client.newCall(request).execute().use { response ->
                response.code to response.body?.string().orEmpty()
            }
            if (resultado.first != HTTP_UNAVAILABLE || reintento >= MAX_REINTENTOS_503) return resultado

            val esperaMs = ESPERA_INICIAL_MS * (1L shl reintento)
            reintento++
            try {
                Thread.sleep(esperaMs)
            } catch (interrumpido: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Se interrumpió el reintento de Gemini.", interrumpido)
            }
        }
    }

    private fun mensajeError(statusCode: Int, body: String): String {
        val detalle = runCatching {
            JSONObject(body).getJSONObject("error").getString("message")
        }.getOrNull()
        return when (statusCode) {
            HTTP_UNAVAILABLE -> "Gemini está con alta demanda (503). La app ya reintentó automáticamente. Espera un momento y pulsa Reintentar."
            HTTP_TOO_MANY_REQUESTS -> "Gemini alcanzó el límite de uso (429). Revisa Uso y límites en Google AI Studio y vuelve a intentarlo más tarde."
            401 -> "Gemini no aceptó la clave API (401). Revisa que local.properties tenga la clave activa y vuelve a compilar la app."
            403 -> "Gemini denegó el acceso (403). Revisa que la clave tenga habilitada la Gemini API y que el proyecto esté activo."
            400 -> if (detalle.orEmpty().contains("API_KEY_INVALID", ignoreCase = true) ||
                detalle.orEmpty().contains("API key not valid", ignoreCase = true)
            ) {
                "Gemini rechazó la clave API. Revisa que sea una clave activa de Google AI Studio y vuelve a compilar la app."
            } else {
                detalle?.let { "Gemini rechazó la solicitud (400): $it" }
                    ?: "Gemini rechazó la solicitud (400). Revisa la imagen e inténtalo de nuevo."
            }
            else -> detalle?.let { "Gemini respondió con error $statusCode: $it" }
                ?: "Gemini respondió con error $statusCode. Inténtalo de nuevo."
        }
    }

    companion object {
        private const val MAX_SIDE = 1600
        private const val JPEG_QUALITY = 82
        private const val HTTP_UNAVAILABLE = 503
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val MAX_REINTENTOS_503 = 2
        private const val ESPERA_INICIAL_MS = 1500L
    }
}

class GeminiApiException(val statusCode: Int, message: String) : IOException(message)
