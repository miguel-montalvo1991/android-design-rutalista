package com.rutalista.app.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.gson.JsonParser
import com.rutalista.app.BuildConfig
import com.rutalista.app.data.model.Direccion
import com.rutalista.app.data.model.OptimizacionRequest
import com.rutalista.app.data.model.OptimizacionResponse
import com.rutalista.app.data.model.RutaDetalle
import com.rutalista.app.data.model.RutaRequest
import com.rutalista.app.data.model.TrabajoRuta
import com.rutalista.app.data.model.VehiculoRuta
import com.rutalista.app.data.remote.OrsApi
import com.rutalista.app.data.remote.RetrofitClient
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import retrofit2.HttpException

class RutaRepository(
    private val api: OrsApi = RetrofitClient.api
) {

    private fun apiKeyConfigurada(): Boolean = BuildConfig.ORS_API_KEY.isNotBlank()

    private fun errorApiKeyFaltante() =
        Exception("Falta configurar ORS_API_KEY en local.properties.")

    // convierte un error HTTP en un mensaje claro para el usuario.
    // Lo usan las tres llamadas a la API (búsqueda, ruta y optimización),
    // así los mensajes son iguales en todas y no se repite código.
    // "accion" describe lo que se intentaba hacer, por ejemplo "calcular la ruta".
    // Importante: el mensaje nunca incluye la clave de API.
    private fun detalleMensajeHttp(e: HttpException): String? = runCatching {
            e.response()?.errorBody()?.string()
                ?.let(JsonParser::parseString)
                ?.asJsonObject
                ?.getAsJsonObject("error")
                ?.get("message")
                ?.asString
        }.getOrNull()

    private fun mensajeParaHttp(
        e: HttpException,
        accion: String,
        detalleServidor: String? = detalleMensajeHttp(e)
    ): String {
        return when (e.code()) {
            401 -> "La clave de API falta o no es válida."
            403 -> "Acceso prohibido: la clave no tiene permiso para este servicio o tiene una restricción."
            429 -> "Se superó el límite de consultas. Espera un momento e inténtalo de nuevo."
            404 -> detalleServidor?.let { "No se pudo $accion: $it" }
                ?: "No se encontró el servicio o punto de la ruta (error 404)."
            else -> "No se pudo $accion (error ${e.code()})."
        }
    }

    // Buscar direcciones
    suspend fun buscarDireccion(texto: String): Result<List<Direccion>> {
        if (!apiKeyConfigurada()) return Result.failure(errorApiKeyFaltante())

        return try {
            val respuesta = api.geocodeSearch(
                apiKey = BuildConfig.ORS_API_KEY,
                texto = texto
            )

            val direcciones = respuesta.features.map { f ->
                Direccion(
                    texto = f.properties.label,
                    lat = f.geometry.coordinates[1],
                    lon = f.geometry.coordinates[0]
                )
            }

            Result.success(direcciones)

        } catch (e: HttpException) {
            // El servidor respondió con un código de error (401, 403, 429, etc.)
            Result.failure(Exception(mensajeParaHttp(e, "buscar la dirección")))

        } catch (e: SocketTimeoutException) {
            // Hay internet, pero el servicio tardó demasiado en responder.
            // Va antes que IOException porque es un tipo más específico de ella.
            Result.failure(Exception("El servicio tardó demasiado en responder."))

        } catch (e: IOException) {
            // Falla de red: sin internet, modo avión, etc.
            Result.failure(Exception("Sin conexión a internet."))

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            Result.failure(Exception("Error al buscar la dirección."))
        }
    }

    // Geocodificación inversa (convertir coordenadas lat/lon en Direccion)
    suspend fun obtenerDireccionDesdeCoordenadas(lat: Double, lon: Double): Result<Direccion> {
        val latFormateada = String.format(java.util.Locale.US, "%.5f", lat)
        val lonFormateada = String.format(java.util.Locale.US, "%.5f", lon)
        val nombreRespaldo = "Ubicación en mapa ($latFormateada, $lonFormateada)"

        return try {
            val respuesta = api.geocodeReverse(
                apiKey = BuildConfig.ORS_API_KEY,
                lon = lon,
                lat = lat,
                tamano = 1
            )

            val label = respuesta.features.firstOrNull()?.properties?.label
            val textoFinal = if (!label.isNullOrBlank()) label else nombreRespaldo

            Result.success(Direccion(texto = textoFinal, lat = lat, lon = lon))

        } catch (e: Exception) {
            // Si falla la geocodificación por red o API key, conservamos las coordenadas
            Result.success(Direccion(texto = nombreRespaldo, lat = lat, lon = lon))
        }
    }

    // Obtener ubicación GPS actual del dispositivo
    suspend fun obtenerUbicacionActualGps(context: Context): Result<Direccion> {
        //  antes de pedir la ubicación se revisan, en este orden, el permiso
        // y el estado del GPS, para dar un mensaje específico en cada caso.
        val tienePermiso =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!tienePermiso) {
            return Result.failure(Exception("Permiso de ubicación denegado."))
        }

        val locationManager = ContextCompat.getSystemService(context, LocationManager::class.java)
        if (locationManager != null && !LocationManagerCompat.isLocationEnabled(locationManager)) {
            return Result.failure(Exception("El GPS está apagado. Enciende la ubicación del dispositivo e inténtalo de nuevo."))
        }

        return try {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            val location = suspendCancellableCoroutine<Location?> { cont ->
                fusedClient.lastLocation
                    .addOnSuccessListener { loc: Location? ->
                        if (loc != null) {
                            if (cont.isActive) cont.resume(loc)
                        } else {
                            fusedClient.getCurrentLocation(
                                Priority.PRIORITY_HIGH_ACCURACY,
                                null
                            ).addOnSuccessListener { curLoc: Location? ->
                                if (cont.isActive) cont.resume(curLoc)
                            }.addOnFailureListener {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }

            if (location != null) {
                val latFormateada = String.format(java.util.Locale.US, "%.5f", location.latitude)
                val lonFormateada = String.format(java.util.Locale.US, "%.5f", location.longitude)
                val nombreGps = "Ubicación GPS ($latFormateada, $lonFormateada)"

                val resultadoGeocodificacion = obtenerDireccionDesdeCoordenadas(location.latitude, location.longitude)
                val direccionFinal = resultadoGeocodificacion.getOrNull()

                if (direccionFinal != null && !direccionFinal.texto.startsWith("Ubicación en mapa")) {
                    Result.success(direccionFinal)
                } else {
                    Result.success(Direccion(texto = nombreGps, lat = location.latitude, lon = location.longitude))
                }
            } else {
                //  permiso y GPS ya están en orden, así que el fallo es de señal
                Result.failure(Exception("No se pudo obtener la señal GPS. Prueba al aire libre e inténtalo de nuevo."))
            }

        } catch (e: SecurityException) {
            Result.failure(Exception("Permiso de ubicación denegado."))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Error al obtener la ubicación GPS."))
        }
    }

    // Calcular ruta respetando el orden de los destinos
    suspend fun calcularRuta(
        origen: Direccion,
        destinos: List<Direccion>
    ): Result<RutaDetalle> {

        if (destinos.isEmpty()) {
            return Result.failure(
                Exception("Agrega al menos un destino.")
            )
        }
        if (!apiKeyConfigurada()) return Result.failure(errorApiKeyFaltante())

        return try {
            val coordenadas = listOf(origen) + destinos

            val solicitud = RutaRequest(
                coordinates = coordenadas.map {
                    listOf(it.lon, it.lat)
                }
            )

            val respuesta = api.calcularRuta(
                apiKey = BuildConfig.ORS_API_KEY,
                solicitud = solicitud
            )

            val ruta = respuesta.routes.firstOrNull()
                ?: throw Exception("No se encontró una ruta.")

            Result.success(ruta)

        } catch (e: HttpException) {
            // Mismos mensajes que en la búsqueda: 401, 403, 429 y otros
            val detalleServidor = detalleMensajeHttp(e)
            val indicePunto = Regex("specified coordinate\\s+(\\d+)")
                .find(detalleServidor.orEmpty())
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()

            if (e.code() == 404 && indicePunto != null) {
                val ubicacion = when {
                    indicePunto == 0 -> "el origen \"${origen.texto}\""
                    indicePunto in 1..destinos.size -> "el destino \"${destinos[indicePunto - 1].texto}\""
                    else -> "el punto ${indicePunto + 1}"
                }
                Result.failure(
                    Exception("No hay una vía a menos de 350 m de $ubicacion. Elige un resultado cercano o ajusta el punto en el mapa.")
                )
            } else {
                Result.failure(Exception(mensajeParaHttp(e, "calcular la ruta", detalleServidor)))
            }

        } catch (e: SocketTimeoutException) {
            Result.failure(Exception("El servicio tardó demasiado en responder."))

        } catch (e: IOException) {
            Result.failure(Exception("Sin conexión a internet."))

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            Result.failure(
                Exception(e.message ?: "Error al calcular la ruta.")
            )
        }
    }

    // Optimizar automáticamente el orden de los destinos
    suspend fun optimizarRuta(
        origen: Direccion,
        destinos: List<Direccion>
    ): Result<OptimizacionResponse> {

        if (destinos.isEmpty()) {
            return Result.failure(
                Exception("Agrega al menos un destino para optimizar.")
            )
        }
        if (!apiKeyConfigurada()) return Result.failure(errorApiKeyFaltante())

        return try {
            val trabajos = destinos.mapIndexed { index, direccion ->
                TrabajoRuta(
                    id = index + 1,
                    location = listOf(direccion.lon, direccion.lat)
                )
            }

            val vehiculo = VehiculoRuta(
                id = 1,
                profile = "driving-car",
                start = listOf(origen.lon, origen.lat)
            )

            val solicitud = OptimizacionRequest(
                jobs = trabajos,
                vehicles = listOf(vehiculo)
            )

            val respuesta = api.optimizarRuta(
                apiKey = BuildConfig.ORS_API_KEY,
                solicitud = solicitud
            )

            if (respuesta.routes.isEmpty()) {
                throw Exception("No se encontró un recorrido optimizado.")
            }

            Result.success(respuesta)

        } catch (e: HttpException) {
            Result.failure(Exception(mensajeParaHttp(e, "optimizar la ruta")))

        } catch (e: SocketTimeoutException) {
            Result.failure(Exception("El servicio tardó demasiado en responder."))

        } catch (e: IOException) {
            Result.failure(Exception("Sin conexión a internet."))

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            Result.failure(
                Exception(e.message ?: "Error al optimizar la ruta.")
            )
        }
    }
}
