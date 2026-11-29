package com.rutalista.app.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object NavegacionHelper {

    fun abrirGoogleMaps(context: Context, lat: Double, lon: Double, label: String) {
        val uri = Uri.parse("geo:$lat,$lon?q=${Uri.encode(label)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$lat,$lon"))
            try {
                context.startActivity(webIntent)
            } catch (ex: Exception) {
                Toast.makeText(context, "No se pudo abrir Google Maps.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun abrirWaze(context: Context, lat: Double, lon: Double) {
        val uri = Uri.parse("https://waze.com/ul?ll=$lat,$lon&navigate=yes")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Waze no está instalado en el dispositivo.", Toast.LENGTH_SHORT).show()
        }
    }
}
