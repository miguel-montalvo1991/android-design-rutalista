package com.rutalista.app.ui.viewmodel
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rutalista.app.data.model.Direccion
import com.rutalista.app.data.model.PedidoExtraido
import com.rutalista.app.data.model.OptimizacionResponse
import com.rutalista.app.data.repository.RutaRepository
import com.rutalista.app.data.remote.LocalOcrApi
import com.rutalista.app.data.repository.IntegracionesRepository
import com.rutalista.app.data.model.GitHubNovedades
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.net.Uri
import com.rutalista.app.core.PolylineDecoder


class RutaViewModel(
    private val repository: RutaRepository = RutaRepository(),
    private val localOcrApi: LocalOcrApi = LocalOcrApi(),
    private val integracionesRepository: IntegracionesRepository = IntegracionesRepository()
) : ViewModel() {

    private val _importacion = MutableStateFlow<ImportacionUiState>(ImportacionUiState.Inicial)
    val importacion: StateFlow<ImportacionUiState> = _importacion.asStateFlow()

    fun analizarImagen(context: Context, uri: Uri) = viewModelScope.launch {
        _importacion.value = ImportacionUiState.Analizando
        try {
            val resultado = withContext(Dispatchers.IO) { localOcrApi.extraerPedidos(context, uri) }
            _importacion.value = if (resultado.pedidos.isEmpty()) {
                ImportacionUiState.Error(resultado.advertencia ?: "No se encontró texto legible en la imagen.")
            } else {
                ImportacionUiState.Revision(resultado.pedidos, error = resultado.advertencia)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _importacion.value = ImportacionUiState.Error(
                mensaje = e.message ?: "No se pudo leer el texto de la imagen.",
                permiteReintento = true
            )
        }
    }

    fun analizarImagen(bitmap: Bitmap) = viewModelScope.launch {
        _importacion.value = ImportacionUiState.Analizando
        try {
            val resultado = withContext(Dispatchers.IO) { localOcrApi.extraerPedidos(bitmap) }
            _importacion.value = if (resultado.pedidos.isEmpty()) {
                ImportacionUiState.Error(resultado.advertencia ?: "No se encontró texto legible en la imagen.")
            } else {
                ImportacionUiState.Revision(resultado.pedidos, error = resultado.advertencia)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _importacion.value = ImportacionUiState.Error(
                mensaje = e.message ?: "No se pudo leer el texto de la imagen.",
                permiteReintento = true
            )
        }
    }

    fun actualizarPedidoImportado(index: Int, pedido: PedidoExtraido) {
        val state = _importacion.value as? ImportacionUiState.Revision ?: return
        if (index !in state.pedidos.indices) return
        // El error de geocodificación puede pertenecer a la dirección anterior.
        // Al editar datos se limpia para no mostrar un mensaje desfasado.
        _importacion.value = state.copy(
            pedidos = state.pedidos.toMutableList().also { it[index] = pedido },
            error = null
        )
    }

    fun quitarPedidoImportado(index: Int) {
        val state = _importacion.value as? ImportacionUiState.Revision ?: return
        _importacion.value = state.copy(pedidos = state.pedidos.filterIndexed { i, _ -> i != index })
    }

    fun confirmarPedidosImportados() = viewModelScope.launch {
        val state = _importacion.value as? ImportacionUiState.Revision ?: return@launch
        if (state.pedidos.isEmpty()) {
            _importacion.value = state.copy(error = "Agrega al menos un pedido antes de continuar.")
            return@launch
        }
        _importacion.value = ImportacionUiState.Geocodificando
        val destinos = mutableListOf<Direccion>()
        for ((index, pedido) in state.pedidos.withIndex()) {
            if (pedido.direccion.isBlank()) {
                _importacion.value = state.copy(error = "Completa la dirección del pedido ${index + 1}.")
                return@launch
            }
            val resultado = withContext(Dispatchers.IO) { repository.buscarDireccion(pedido.direccion) }
            val direccion = resultado.getOrNull()?.firstOrNull()
            if (direccion == null) {
                val detalle = resultado.exceptionOrNull()?.message
                val mensaje = if (detalle != null) {
                    "No se pudo buscar la dirección actual (${pedido.direccion}): $detalle"
                } else {
                    "No se encontró la dirección actual (${pedido.direccion}). Agrega barrio, ciudad y departamento, y vuelve a confirmar."
                }
                _importacion.value = state.copy(error = mensaje)
                return@launch
            }
            destinos += direccion.copy(nombre = pedido.nombre, telefono = pedido.telefono, notas = pedido.notas)
        }
        val agregados = destinos.count { agregar(it) }
        _importacion.value = ImportacionUiState.Confirmada(agregados)
    }

    fun cerrarImportacion() { _importacion.value = ImportacionUiState.Inicial }

    private val _recomendacionJornada = MutableStateFlow<String?>(null)
    val recomendacionJornada: StateFlow<String?> = _recomendacionJornada.asStateFlow()
    private val _recomendacionError = MutableStateFlow<String?>(null)
    val recomendacionError: StateFlow<String?> = _recomendacionError.asStateFlow()
    private val _novedadesGitHub = MutableStateFlow<GitHubNovedades?>(null)
    val novedadesGitHub: StateFlow<GitHubNovedades?> = _novedadesGitHub.asStateFlow()
    private val _githubError = MutableStateFlow<String?>(null)
    val githubError: StateFlow<String?> = _githubError.asStateFlow()
    private val _githubCargando = MutableStateFlow(false)
    val githubCargando: StateFlow<Boolean> = _githubCargando.asStateFlow()

    fun cargarNovedadesGitHub() {
        if (_githubCargando.value || _novedadesGitHub.value != null) return
        viewModelScope.launch {
            _githubCargando.value = true
            integracionesRepository.obtenerNovedades().fold(
                onSuccess = { _novedadesGitHub.value = it },
                onFailure = { _githubError.value = "No se pudieron cargar las novedades de GitHub." }
            )
            _githubCargando.value = false
        }
    }

    fun generarRecomendacionLocal(
        origen: Direccion?,
        destinos: List<Direccion>,
        distanciaMetros: Double?,
        duracionSegundos: Double?
    ) {
        if (origen == null || destinos.isEmpty()) {
            _recomendacionError.value = "Selecciona un origen y al menos un destino para generar el resumen."
            return
        }
        _recomendacionError.value = null
        _recomendacionJornada.value = buildString {
            appendLine("Jornada con ${destinos.size} ${if (destinos.size == 1) "destino" else "destinos"} desde ${origen.texto}.")
            distanciaMetros?.let { appendLine("Distancia estimada por ORS: ${"%.1f".format(Locale.US, it / 1000)} km.") }
            duracionSegundos?.let { appendLine("Duración estimada por ORS: ${"%.0f".format(Locale.US, it / 60)} minutos.") }
            appendLine("Orden de paradas: ${destinos.mapIndexed { i, d -> "${i + 1}. ${d.texto}" }.joinToString("; ")}.")
            append("Recomendación: sigue este orden y confirma la dirección e instrucciones de entrega en cada parada.")
        }
    }

    private val _origen = MutableStateFlow<Direccion?>(null)
    val origen: StateFlow<Direccion?> = _origen.asStateFlow()

    private val _busqueda = MutableStateFlow<BusquedaUiState>(BusquedaUiState.Inicial)
    val busqueda: StateFlow<BusquedaUiState> = _busqueda.asStateFlow()

    private val _pedidos = MutableStateFlow<List<Direccion>>(emptyList())
    val pedidos: StateFlow<List<Direccion>> = _pedidos.asStateFlow()

    private val _ruta = MutableStateFlow<RutaUiState>(RutaUiState.Inicial)
    val ruta: StateFlow<RutaUiState> = _ruta.asStateFlow()

    private val _optimizacion = MutableStateFlow<OptimizacionUiState>(OptimizacionUiState.Inicial)
    val optimizacion: StateFlow<OptimizacionUiState> = _optimizacion.asStateFlow()

    private val _ubicacionGps = MutableStateFlow<UbicacionGpsUiState>(UbicacionGpsUiState.Inicial)
    val ubicacionGps: StateFlow<UbicacionGpsUiState> = _ubicacionGps.asStateFlow()

    private val _geocodificacionMapa = MutableStateFlow<GeocodeMapaUiState>(GeocodeMapaUiState.Inicial)
    val geocodificacionMapa: StateFlow<GeocodeMapaUiState> = _geocodificacionMapa.asStateFlow()

    data class JornadaLocal(
        val origen: Direccion?,
        val pedidos: List<Direccion>,
        val detalle: com.rutalista.app.data.model.RutaDetalle?,
        val completados: Int,
        val navegador: String
    )

    private var almacenamiento: android.content.SharedPreferences? = null
    private val gson = com.google.gson.Gson()
    private val _completados = MutableStateFlow(0)
    val completados = _completados.asStateFlow()
    private val _navegador = MutableStateFlow("")
    val navegador = _navegador.asStateFlow()

    fun restaurarJornada(context: Context) {
        if (almacenamiento != null) return
        almacenamiento = context.applicationContext.getSharedPreferences("jornada_local", Context.MODE_PRIVATE)
        val json = almacenamiento?.getString("jornada", null) ?: return
        val guardada = runCatching { gson.fromJson(json, JornadaLocal::class.java) }.getOrNull() ?: return
        _origen.value = guardada.origen
        _pedidos.value = guardada.pedidos
        _completados.value = guardada.completados.coerceIn(0, guardada.pedidos.size)
        _navegador.value = guardada.navegador
        val origen = guardada.origen
        val detalle = guardada.detalle
        if (origen != null && detalle != null) {
            _ruta.value = RutaUiState.Exito(detalle, origen, guardada.pedidos,
                PolylineDecoder.decodificar(detalle.geometry.orEmpty()))
        }
    }

    private fun guardarJornada(): Boolean {
        val prefs = almacenamiento ?: return false
        val detalle = (_ruta.value as? RutaUiState.Exito)?.ruta
        return prefs.edit().putString("jornada", gson.toJson(JornadaLocal(
            _origen.value, _pedidos.value, detalle, _completados.value, _navegador.value
        ))).commit()
    }

    fun seleccionarNavegador(valor: String): Boolean {
        val anterior = _navegador.value
        _navegador.value = valor
        if (guardarJornada()) return true
        _navegador.value = anterior
        return false
    }

    fun finalizarPedido(): Boolean {
        val anterior = _completados.value
        if (anterior >= _pedidos.value.size) return false
        _completados.value = anterior + 1
        if (guardarJornada()) return true
        _completados.value = anterior
        return false
    }

    // COMMIT 4a: borra la ruta y la optimización anteriores.
    // Se llama cada vez que cambian el origen o los destinos, porque
    // el resultado viejo ya no corresponde a los datos actuales.
    private fun reiniciarResultados() {
        _ruta.value = RutaUiState.Inicial
        _optimizacion.value = OptimizacionUiState.Inicial
        _recomendacionJornada.value = null
        _recomendacionError.value = null
        _completados.value = 0
        _navegador.value = ""
        guardarJornada()
    }

    // ESTABLECER Y GESTIONAR ORIGEN
    fun establecerOrigen(direccion: Direccion?) {
        _origen.value = direccion
        reiniciarResultados()
    }

    // BUSCAR DIRECCIONES MANUALMENTE
    fun buscar(texto: String) {
        if (texto.isBlank()) {
            _busqueda.value = BusquedaUiState.Inicial
            return
        }

        viewModelScope.launch {
            _busqueda.value = BusquedaUiState.Cargando

            try {
                repository.buscarDireccion(texto).fold(
                    onSuccess = {
                        _busqueda.value = BusquedaUiState.Exito(it)
                    },
                    onFailure = {
                        _busqueda.value = BusquedaUiState.Error(
                            it.message ?: "Error al buscar direcciones."
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _busqueda.value = BusquedaUiState.Error(
                    e.message ?: "Error inesperado."
                )
            }
        }
    }

    // Limpiar búsqueda
    fun limpiarBusqueda() {
        _busqueda.value = BusquedaUiState.Inicial
    }

    // AGREGAR DESTINO (devuelve false si ya estaba en la lista)
    fun agregar(direccion: Direccion): Boolean {
        val yaExiste = _pedidos.value.any {
            kotlin.math.abs(it.lat - direccion.lat) < 0.00001 &&
                    kotlin.math.abs(it.lon - direccion.lon) < 0.00001
        }
        if (yaExiste) return false
        _pedidos.value = _pedidos.value + direccion
        reiniciarResultados() // COMMIT 4a: la lista cambió
        return true
    }

    // ELIMINAR DESTINO
    fun quitar(direccion: Direccion) {
        _pedidos.value = _pedidos.value - direccion
        reiniciarResultados() // COMMIT 4a: la lista cambió
    }

    // REEMPLAZAR DESTINO
    fun reemplazarDestino(index: Int, nuevaDireccion: Direccion) {
        val listaActual = _pedidos.value.toMutableList()
        if (index in listaActual.indices) {
            listaActual[index] = nuevaDireccion.copy(
                nombre = listaActual[index].nombre,
                telefono = listaActual[index].telefono,
                notas = listaActual[index].notas
            )
            _pedidos.value = listaActual
            reiniciarResultados() // COMMIT 4a: la lista cambió
        }
    }

    // MOVER DESTINO ARRIBA
    fun moverArriba(index: Int) {
        val lista = _pedidos.value.toMutableList()
        if (index > 0 && index < lista.size) {
            val temp = lista[index]
            lista[index] = lista[index - 1]
            lista[index - 1] = temp
            _pedidos.value = lista
            reiniciarResultados()
            _origen.value?.let { calcularRuta(it) }
        }
    }

    // MOVER DESTINO ABAJO
    fun moverAbajo(index: Int) {
        val lista = _pedidos.value.toMutableList()
        if (index >= 0 && index < lista.size - 1) {
            val temp = lista[index]
            lista[index] = lista[index + 1]
            lista[index + 1] = temp
            _pedidos.value = lista
            reiniciarResultados()
            _origen.value?.let { calcularRuta(it) }
        }
    }

    // OBTENER UBICACIÓN ACTUAL POR GPS
    fun obtenerUbicacionGps(
        context: Context,
        esOrigen: Boolean = false,
        indexDestino: Int? = null
    ) {
        viewModelScope.launch {
            _ubicacionGps.value = UbicacionGpsUiState.Cargando
            repository.obtenerUbicacionActualGps(context).fold(
                onSuccess = { direccion ->
                    _ubicacionGps.value = UbicacionGpsUiState.Exito(direccion)
                    if (esOrigen) {
                        establecerOrigen(direccion)
                    } else if (indexDestino != null) {
                        reemplazarDestino(indexDestino, direccion)
                    } else {
                        agregar(direccion)
                    }
                },
                onFailure = { error ->
                    _ubicacionGps.value = UbicacionGpsUiState.Error(
                        error.message ?: "No se pudo obtener la ubicación GPS."
                    )
                }
            )
        }
    }

    // GEOCODIFICAR PUNTO EN MAPA
    fun geocodificarPuntoMapa(lat: Double, lon: Double, onResultado: (Direccion) -> Unit) {
        viewModelScope.launch {
            _geocodificacionMapa.value = GeocodeMapaUiState.Cargando
            repository.obtenerDireccionDesdeCoordenadas(lat, lon).fold(
                onSuccess = { direccion ->
                    _geocodificacionMapa.value = GeocodeMapaUiState.Exito(direccion)
                    onResultado(direccion)
                },
                onFailure = {
                    val fallback = Direccion(
                        texto = String.format(Locale.US, "Mapa (%.5f, %.5f)", lat, lon),
                        lat = lat,
                        lon = lon
                    )
                    _geocodificacionMapa.value = GeocodeMapaUiState.Exito(fallback)
                    onResultado(fallback)
                }
            )
        }
    }

    // CALCULAR RUTA
    fun calcularRuta(origen: Direccion? = _origen.value) {
        if (origen == null) {
            _ruta.value = RutaUiState.Error("Selecciona un origen primero.")
            return
        }
        val destinos = _pedidos.value

        viewModelScope.launch {
            calcularRutaYActualizar(origen, destinos)
        }
    }

    private suspend fun calcularRutaYActualizar(origen: Direccion, destinos: List<Direccion>) {
        _ruta.value = RutaUiState.Cargando
        try {
            repository.calcularRuta(origen, destinos).fold(
                onSuccess = { rutaDetalle ->
                    // Decodificar la geometría aquí mantiene la vista libre de lógica de API.
                    _ruta.value = RutaUiState.Exito(
                        ruta = rutaDetalle,
                        origen = origen,
                        destinos = destinos,
                        puntosRuta = PolylineDecoder.decodificar(rutaDetalle.geometry.orEmpty())
                    )
                    guardarJornada()
                },
                onFailure = {
                    _ruta.value = RutaUiState.Error(it.message ?: "Error al calcular la ruta.")
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _ruta.value = RutaUiState.Error(e.message ?: "Error inesperado.")
        }
    }

    // OPTIMIZAR DESTINOS (Orden óptimo sin devoluciones ni rodeos)
    fun optimizarRuta(
        origen: Direccion? = _origen.value,
        onRutaPreparada: ((Boolean) -> Unit)? = null
    ) {
        if (origen == null) {
            _optimizacion.value = OptimizacionUiState.Error("Selecciona un origen primero.")
            onRutaPreparada?.invoke(false)
            return
        }
        val destinos = _pedidos.value
        if (destinos.isEmpty()) {
            _optimizacion.value = OptimizacionUiState.Error("Agrega al menos un destino para optimizar.")
            onRutaPreparada?.invoke(false)
            return
        }

        viewModelScope.launch {
            _optimizacion.value = OptimizacionUiState.Cargando

            try {
                var destinosOptimizados: List<Direccion> = emptyList()

                repository.optimizarRuta(origen, destinos).fold(
                    onSuccess = { optResponse ->
                        val pasadas = optResponse.routes.firstOrNull()?.steps?.filter { it.type == "job" }
                        if (!pasadas.isNullOrEmpty()) {
                            destinosOptimizados = pasadas.mapNotNull { step ->
                                val index = (step.id ?: 1) - 1
                                destinos.getOrNull(index)
                            }
                        }
                    },
                    onFailure = {
                        destinosOptimizados = optimizarLocalmente(origen, destinos)
                    }
                )

                if (destinosOptimizados.isEmpty()) {
                    destinosOptimizados = optimizarLocalmente(origen, destinos)
                }

                // Actualizar la lista con el orden óptimo sin devoluciones
                _pedidos.value = destinosOptimizados
                reiniciarResultados()
                _optimizacion.value = OptimizacionUiState.ExitoLocal("¡Destinos reordenados automáticamente en el mejor orden!")

                // Esperar a tener el cálculo de carretera antes de dejar avanzar al resumen.
                calcularRutaYActualizar(origen, destinosOptimizados)
                onRutaPreparada?.invoke(_ruta.value is RutaUiState.Exito)

            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                val ordenLocal = optimizarLocalmente(origen, destinos)
                _pedidos.value = ordenLocal
                reiniciarResultados()
                _optimizacion.value = OptimizacionUiState.ExitoLocal("¡Destinos reordenados automáticamente para no devolverte!")
                calcularRutaYActualizar(origen, ordenLocal)
                onRutaPreparada?.invoke(_ruta.value is RutaUiState.Exito)
            }
        }
    }

    private fun optimizarLocalmente(origen: Direccion, destinos: List<Direccion>): List<Direccion> {
        if (destinos.size <= 1) return destinos
        val pendientes = destinos.toMutableList()
        val ordenados = mutableListOf<Direccion>()
        var actualLat = origen.lat
        var actualLon = origen.lon

        while (pendientes.isNotEmpty()) {
            val masCercano = pendientes.minByOrNull { d ->
                distanciaHaversine(actualLat, actualLon, d.lat, d.lon)
            } ?: break
            ordenados.add(masCercano)
            pendientes.remove(masCercano)
            actualLat = masCercano.lat
            actualLon = masCercano.lon
        }
        return ordenados
    }

    private fun distanciaHaversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }
}

sealed interface ImportacionUiState {
    data object Inicial : ImportacionUiState
    data object Analizando : ImportacionUiState
    data object Geocodificando : ImportacionUiState
    data class Revision(val pedidos: List<PedidoExtraido>, val error: String? = null) : ImportacionUiState
    data class Error(val mensaje: String, val permiteReintento: Boolean = true) : ImportacionUiState
    data class Confirmada(val cantidad: Int) : ImportacionUiState
}

// ESTADOS DE OPTIMIZACIÓN Y UBICACIÓN
sealed interface OptimizacionUiState {
    data object Inicial : OptimizacionUiState
    data object Cargando : OptimizacionUiState
    data class Exito(val resultado: OptimizacionResponse) : OptimizacionUiState
    data class ExitoLocal(val mensaje: String) : OptimizacionUiState
    data class Error(val mensaje: String) : OptimizacionUiState
}

sealed interface UbicacionGpsUiState {
    data object Inicial : UbicacionGpsUiState
    data object Cargando : UbicacionGpsUiState
    data class Exito(val direccion: Direccion) : UbicacionGpsUiState
    data class Error(val mensaje: String) : UbicacionGpsUiState
}

sealed interface GeocodeMapaUiState {
    data object Inicial : GeocodeMapaUiState
    data object Cargando : GeocodeMapaUiState
    data class Exito(val direccion: Direccion) : GeocodeMapaUiState
    data class Error(val mensaje: String) : GeocodeMapaUiState
}
