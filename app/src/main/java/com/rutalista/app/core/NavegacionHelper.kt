package com.rutalista.app.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Utilidades para abrir apps de navegación externas (Google Maps y Waze).
 */
object NavegacionHelper {

    /**
     * Abre Google Maps e inicia la navegación giro a giro hacia el destino.
     *
     * - "google.navigation:q=lat,lon" arranca directamente la guía por voz.
     *   Antes se usaba "geo:", que solo mostraba un punto en el mapa.
     * - mode=d -> conduciendo. Para moto usa mode=l (two-wheeler).
     * - El parámetro [label] se conserva para no tocar las llamadas existentes
     *   (RutaScreen.kt), aunque google.navigation no lo usa.
     */
    fun abrirGoogleMaps(context: Context, lat: Double, lon: Double, label: String) {
        // Intent principal: navegación giro a giro en la app de Google Maps
        val navUri = Uri.parse("google.navigation:q=$lat,$lon&mode=d")
        val navIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
            setPackage("com.google.android.apps.maps")
        }
        try {
            context.startActivity(navIntent)
        } catch (e: Exception) {
            // Respaldo: URL web de direcciones. "dir_action=navigate" pide
            // iniciar la navegación (si Maps no está instalado, abre el navegador).
            val webUri = Uri.parse(
                "https://www.google.com/maps/dir/?api=1" +
                        "&destination=$lat,$lon&travelmode=driving&dir_action=navigate"
            )
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
            } catch (ex: Exception) {
                Toast.makeText(context, "No se pudo abrir Google Maps.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Abre Waze e inicia la navegación hacia el destino.
     * "navigate=yes" hace que Waze arranque la ruta de inmediato.
     */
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