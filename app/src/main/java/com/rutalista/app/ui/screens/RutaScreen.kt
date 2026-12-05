package com.rutalista.app.ui.screens

import android.app.Activity
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.rutalista.app.core.NavegacionHelper
import com.rutalista.app.core.PolylineDecoder
import com.rutalista.app.ui.components.HeaderRutaLista
import com.rutalista.app.ui.components.MapaRutaDialog
import com.rutalista.app.ui.components.MapaSeleccionDialog
import com.rutalista.app.ui.theme.*
import com.rutalista.app.ui.viewmodel.*
import com.yalantis.ucrop.UCrop
import java.util.Locale
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RutaScreen(
    viewModel: RutaViewModel,
    onNavigateToReview: (() -> Unit)? = null
) {

    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var textoBusqueda by remember { mutableStateOf("") }
    var modoSeleccionOrigen by remember { mutableStateOf(true) } // true: para origen, false: para agregar destino
    var indexReemplazarDestino by remember { mutableStateOf<Int?>(null) }

    var mostrarMapaDialog by remember { mutableStateOf(false) }
    var mostrarImportacion by remember { mutableStateOf(false) }
    var ultimaImagenUri by remember { mutableStateOf<Uri?>(null) }
    var uriFotoCamara by remember { mutableStateOf<Uri?>(null) }
    var uriFotoRecortada by remember { mutableStateOf<Uri?>(null) }
    var uriRecortePendiente by remember { mutableStateOf<Uri?>(null) }

    val origen by viewModel.origen.collectAsState()
    val busqueda by viewModel.busqueda.collectAsState()
    val pedidos by viewModel.pedidos.collectAsState()
    val ruta by viewModel.ruta.collectAsState()
    val ubicacionGpsState by viewModel.ubicacionGps.collectAsState()
    val importacion by viewModel.importacion.collectAsState()

    fun borrarUriTemporal(uri: Uri?) {
        if (uri != null) runCatching { context.contentResolver.delete(uri, null, null) }
    }

    val recorteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val destino = uriRecortePendiente
        uriRecortePendiente = null
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val recortada = UCrop.getOutput(result.data!!)
            if (recortada != null) {
                uriFotoRecortada = recortada
                ultimaImagenUri = recortada
                viewModel.analizarImagen(context, recortada)
            } else {
                borrarUriTemporal(destino)
                Toast.makeText(context, "No se pudo guardar la foto recortada.", Toast.LENGTH_LONG).show()
            }
        } else {
            borrarUriTemporal(destino)
            if (result.resultCode == UCrop.RESULT_ERROR) {
                val mensaje = result.data?.let { UCrop.getError(it) }?.localizedMessage
                    ?: "No se pudo recortar la imagen."
                Toast.makeText(context, mensaje, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun recortarImagen(uri: Uri) {
        borrarUriTemporal(uriFotoRecortada)
        uriFotoRecortada = null
        ultimaImagenUri = null

        val destino = crearUriCapturaPedido(context, "recorte_")
        if (destino == null) {
            Toast.makeText(context, "No se pudo preparar el recorte. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
            return
        }

        uriRecortePendiente = destino
        runCatching {
            val opciones = UCrop.Options().apply {
                setToolbarTitle("Recortar foto del pedido")
                setCompressionFormat(Bitmap.CompressFormat.JPEG)
                setCompressionQuality(95)
                setFreeStyleCropEnabled(true)
                setShowCropGrid(true)
            }
            UCrop.of(uri, destino)
                .withMaxResultSize(4000, 4000)
                .withOptions(opciones)
                .start(context, recorteLauncher)
        }.onFailure { error ->
            borrarUriTemporal(destino)
            uriRecortePendiente = null
            Toast.makeText(context, error.localizedMessage ?: "No se pudo abrir el recortador.", Toast.LENGTH_LONG).show()
        }
    }

    val galeriaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            borrarUriTemporal(uriFotoCamara)
            uriFotoCamara = null
            recortarImagen(uri)
        }
    }
    val camaraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { guardada ->
        val uri = uriFotoCamara
        if (guardada && uri != null) {
            // La cámara entrega la foto directamente al OCR. El recortador
            // queda disponible solo para imágenes seleccionadas de la galería.
            ultimaImagenUri = uri
            viewModel.analizarImagen(context, uri)
        } else {
            borrarUriTemporal(uri)
            uriFotoCamara = null
        }
    }

    // Manejador de permisos de ubicación GPS
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineGranted || coarseGranted) {
            viewModel.obtenerUbicacionGps(
                context = context,
                esOrigen = modoSeleccionOrigen,
                indexDestino = indexReemplazarDestino
            )
            indexReemplazarDestino = null
        } else {
            Toast.makeText(
                context,
                "Permiso de ubicación denegado. Puedes ingresarla manualmente o en el mapa.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun solicitarUbicacionGps(esOrigen: Boolean, indexDestino: Int? = null) {
        modoSeleccionOrigen = esOrigen
        indexReemplazarDestino = indexDestino

        val finePermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarsePermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (finePermission || coarsePermission) {
            viewModel.obtenerUbicacionGps(
                context = context,
                esOrigen = esOrigen,
                indexDestino = indexDestino
            )
            indexReemplazarDestino = null
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    Scaffold(
        containerColor = SoftBlueBg
    ) { padding ->

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            // 1. Header de la aplicación
            item {
                HeaderRutaLista()
            }

            item {
                OutlinedButton(
                    onClick = { mostrarImportacion = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.DocumentScanner, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Importar pedidos desde una foto")
                }
            }

            // 2. Buscador Manual e Interactivo de Direcciones
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceLight),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "1. Búsqueda y Selección Manual",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = PrimaryNavy
                            )
                        )

                        OutlinedTextField(
                            value = textoBusqueda,
                            onValueChange = { textoBusqueda = it },
                            label = { Text("Escribe o pega una dirección") },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = PrimaryNavy)
                            },
                            trailingIcon = {
                                if (textoBusqueda.isNotEmpty()) {
                                    IconButton(onClick = {
                                        textoBusqueda = ""
                                        viewModel.limpiarBusqueda()
                                    }) {
                                        Icon(imageVector = Icons.Default.Clear, contentDescription = "Limpiar")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                keyboardController?.hide()
                                viewModel.buscar(textoBusqueda)
                            }),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    keyboardController?.hide()
                                    viewModel.buscar(textoBusqueda)
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryNavy),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Buscar")
                            }

                            // Botón de Abrir Mapa
                            OutlinedButton(
                                onClick = {
                                    modoSeleccionOrigen = true
                                    mostrarMapaDialog = true
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Mapa")
                            }
                        }

                        // Estado de Búsqueda
                        when (busqueda) {
                            is BusquedaUiState.Cargando ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Buscando direcciones...", style = MaterialTheme.typography.bodySmall)
                                }

                            is BusquedaUiState.Error ->
                                Text(
                                    text = (busqueda as BusquedaUiState.Error).mensaje,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )

                            is BusquedaUiState.Inicial -> Unit

                            is BusquedaUiState.Exito -> {
                                val cantidad = (busqueda as BusquedaUiState.Exito).resultados.size
                                Text(
                                    text = if (cantidad == 0) {
                                        "No se encontraron direcciones"
                                    } else {
                                        "Sugerencias encontradas ($cantidad):"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, color = PrimaryNavy)
                                )
                            }
                        }
                    }
                }
            }

            // Resultados de Sugerencias de Búsqueda
            if (busqueda is BusquedaUiState.Exito) {
                items((busqueda as BusquedaUiState.Exito).resultados) { direccion ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = buildString {
                                    if (!direccion.nombre.isNullOrBlank()) append("${direccion.nombre} · ")
                                    append(direccion.texto)
                                    if (!direccion.telefono.isNullOrBlank()) append("\nTel: ${direccion.telefono}")
                                    if (!direccion.notas.isNullOrBlank()) append("\nNotas: ${direccion.notas}")
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = {
                                    val agregado = viewModel.agregar(direccion)
                                    Toast.makeText(
                                        context,
                                        if (agregado) "Destino agregado" else "Ese destino ya está en la lista",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    viewModel.limpiarBusqueda()
                                    textoBusqueda = ""
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryNavy),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Agregar Destino", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 3. Tarjeta de Origen
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = PrimaryNavy),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = AccentYellow
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Punto de Origen",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }

                            if (origen != null) {
                                TextButton(onClick = { viewModel.establecerOrigen(null) }) {
                                    Text("Borrar", color = Color.White.copy(alpha = 0.7f))
                                }
                            }
                        }

                        if (origen != null) {
                            Text(
                                text = origen!!.texto,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        } else {
                            Text(
                                text = "No se ha seleccionado una dirección de origen.",
                                style = MaterialTheme.typography.bodySmall.copy(color = Color.White.copy(alpha = 0.7f))
                            )
                        }

                        // Botones de 3 métodos para Origen
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    modoSeleccionOrigen = true
                                    mostrarMapaDialog = true
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentYellow, contentColor = PrimaryNavy),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Mapa", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            Button(
                                onClick = { solicitarUbicacionGps(esOrigen = true) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.2f), contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(imageVector = Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("GPS", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Status de GPS si está cargando o con error
            item {
                when (ubicacionGpsState) {
                    is UbicacionGpsUiState.Cargando ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Obteniendo posición GPS...", style = MaterialTheme.typography.bodySmall)
                        }

                    is UbicacionGpsUiState.Error ->
                        Text(
                            text = (ubicacionGpsState as UbicacionGpsUiState.Error).mensaje,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                    else -> Unit
                }
            }

            // 4. Lista de Destinos Seleccionados
            item {
                Text(
                    text = "Destinos seleccionados (${pedidos.size})",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = PrimaryNavy
                    )
                )
            }

            if (pedidos.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceLight)
                    ) {
                        Text(
                            text = "Aún no has agregado ningún destino. Utiliza la búsqueda manual, el mapa o el GPS para añadir paradas a tu recorrido.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted),
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(pedidos) { index, direccion ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceLight),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(PrimaryNavy),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    color = AccentYellow,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Texto de la dirección del destino
                            Text(
                                text = buildString {
                                    if (!direccion.nombre.isNullOrBlank()) append("${direccion.nombre} · ")
                                    append(direccion.texto)
                                    if (!direccion.telefono.isNullOrBlank()) append("\nTel: ${direccion.telefono}")
                                    if (!direccion.notas.isNullOrBlank()) append("\nNotas: ${direccion.notas}")
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = PrimaryNavy
                                ),
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(onClick = { viewModel.quitar(direccion) }) {
                                Icon(imageVector = Icons.Default.Delete, contentDescription = "Quitar", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // 5. Botón Principal de Acción (Optimizar e Ir a Revisión)
            item {
                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        viewModel.optimizarRuta { rutaLista ->
                            if (rutaLista) onNavigateToReview?.invoke()
                        }
                    },
                    enabled = origen != null && pedidos.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentYellow,
                        contentColor = PrimaryNavy
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(imageVector = Icons.Default.Directions, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Optimizar Orden de Destinos", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }

            // 6. Resultado de la Ruta
            item {
                when (ruta) {
                    is RutaUiState.Cargando ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = SurfaceLight)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Calculando la mejor ruta...")
                            }
                        }

                    is RutaUiState.Error ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        ) {
                            Text(
                                text = (ruta as RutaUiState.Error).mensaje,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }

                    is RutaUiState.Exito -> {
                        val rutaExitosa = ruta as RutaUiState.Exito
                        val resultado = rutaExitosa.ruta
                        val destinosSecuencia = rutaExitosa.destinos
                        val pedidoActual by viewModel.completados.collectAsState()
                        val navegadorElegido by viewModel.navegador.collectAsState()

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceLight),
                                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Resultado de la Ruta",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = PrimaryNavy)
                                    )
                                    Text("Distancia total: ${formatearDistancia(resultado.summary?.distance ?: 0.0)}")
                                    Text("Duración estimada: ${formatearDuracion(resultado.summary?.duration ?: 0.0)}")
                                }
                            }

                            var mostrarSelectorNavegacion by remember { mutableStateOf(false) }
                            var mostrarMapaRutaDialog by remember { mutableStateOf(false) }

                            Button(
                                onClick = { mostrarSelectorNavegacion = true },
                                enabled = pedidoActual < destinosSecuencia.size,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryNavy),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Navigation, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (navegadorElegido.isEmpty()) "Iniciar Recorrido / Navegación" else "Continuar recorrido", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }

                            if (navegadorElegido.isNotEmpty()) {
                                Text("Entregas completadas: $pedidoActual de ${destinosSecuencia.size}")
                                val actual = destinosSecuencia.getOrNull(pedidoActual)
                                if (actual != null) {
                                    Text("Pedido actual: ${actual.texto}")
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            if (viewModel.finalizarPedido()) {
                                                destinosSecuencia.getOrNull(viewModel.completados.value)?.let { siguiente ->
                                                    when (navegadorElegido) {
                                                        "maps" -> NavegacionHelper.abrirGoogleMaps(context, siguiente.lat, siguiente.lon, siguiente.texto)
                                                        "waze" -> NavegacionHelper.abrirWaze(context, siguiente.lat, siguiente.lon)
                                                    }
                                                }
                                            }
                                        }
                                    ) { Text("Finalizar pedido") }
                                } else {
                                    Text("Todas las entregas completadas")
                                }
                            }

                            if (mostrarSelectorNavegacion) {
                                AlertDialog(
                                    onDismissRequest = { mostrarSelectorNavegacion = false },
                                    title = { Text("Elegir Navegador") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("¿Cómo deseas navegar hacia el destino actual?")
                                            Button(
                                                onClick = {
                                                    mostrarSelectorNavegacion = false
                                                    val destino = destinosSecuencia.getOrNull(pedidoActual)
                                                    if (destino != null) {
                                                        if (viewModel.seleccionarNavegador("maps")) {
                                                            NavegacionHelper.abrirGoogleMaps(context, destino.lat, destino.lon, destino.texto)
                                                        } else Toast.makeText(context, "No se pudo guardar la jornada.", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "No hay destinos agregados.", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryNavy)
                                            ) {
                                                Text("Google Maps")
                                            }
                                            Button(
                                                onClick = {
                                                    mostrarSelectorNavegacion = false
                                                    val destino = destinosSecuencia.getOrNull(pedidoActual)
                                                    if (destino != null) {
                                                        if (viewModel.seleccionarNavegador("waze")) {
                                                            NavegacionHelper.abrirWaze(context, destino.lat, destino.lon)
                                                        } else Toast.makeText(context, "No se pudo guardar la jornada.", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "No hay destinos agregados.", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryNavy)
                                            ) {
                                                Text("Waze")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    mostrarSelectorNavegacion = false
                                                    mostrarMapaRutaDialog = true
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("Mapa Interno (osmdroid)")
                                            }
                                        }
                                    },
                                    confirmButton = {},
                                    dismissButton = {
                                        TextButton(onClick = { mostrarSelectorNavegacion = false }) {
                                            Text("Cancelar")
                                        }
                                    }
                                )
                            }

                            if (mostrarMapaRutaDialog) {
                                val geometria = resultado.geometry ?: ""
                                val puntosRuta = PolylineDecoder.decodificar(geometria)
                                if (origen != null) {
                                    MapaRutaDialog(
                                        origen = origen!!,
                                        destinos = pedidos,
                                        puntosRuta = puntosRuta,
                                        onDismiss = { mostrarMapaRutaDialog = false }
                                    )
                                }
                            }
                        }
                    }

                    is RutaUiState.Inicial -> Unit
                }
            }
        }
    }

    // Modal de Mapa osmdroid
    if (mostrarMapaDialog) {
        val puntoInit = if (modoSeleccionOrigen) origen else indexReemplazarDestino?.let { pedidos.getOrNull(it) }

        MapaSeleccionDialog(
            puntoInicial = puntoInit,
            onConfirmar = { direccionSeleccionada ->
                if (modoSeleccionOrigen) {
                    viewModel.establecerOrigen(direccionSeleccionada)
                } else if (indexReemplazarDestino != null) {
                    viewModel.reemplazarDestino(indexReemplazarDestino!!, direccionSeleccionada)
                    indexReemplazarDestino = null
                } else {
                    val agregado = viewModel.agregar(direccionSeleccionada)
                    Toast.makeText(
                        context,
                        if (agregado) "Destino agregado" else "Ese destino ya está en la lista",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                mostrarMapaDialog = false
            },
            onGeocodificarRequest = { lat, lon, callback ->
                viewModel.geocodificarPuntoMapa(lat, lon, callback)
            },
            onDismiss = {
                mostrarMapaDialog = false
                indexReemplazarDestino = null
            }
        )
    }

    if (mostrarImportacion) {
        ImportarPedidosDialog(
            state = importacion,
            onCamara = {
                val uri = crearUriCapturaPedido(context)
                if (uri == null) {
                    Toast.makeText(context, "No se pudo preparar la foto. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
                } else {
                    borrarUriTemporal(uriFotoCamara)
                    borrarUriTemporal(uriFotoRecortada)
                    uriFotoRecortada = null
                    ultimaImagenUri = null
                    uriFotoCamara = uri
                    camaraLauncher.launch(uri)
                }
            },
            onGaleria = { galeriaLauncher.launch("image/*") },
            onReintentar = {
                when {
                    ultimaImagenUri != null -> viewModel.analizarImagen(context, ultimaImagenUri!!)
                    else -> galeriaLauncher.launch("image/*")
                }
            },
            onActualizar = viewModel::actualizarPedidoImportado,
            onQuitar = viewModel::quitarPedidoImportado,
            onConfirmar = viewModel::confirmarPedidosImportados,
            onCerrar = {
                mostrarImportacion = false
                viewModel.cerrarImportacion()
                borrarUriTemporal(uriFotoCamara)
                borrarUriTemporal(uriFotoRecortada)
                borrarUriTemporal(uriRecortePendiente)
                uriFotoCamara = null
                uriFotoRecortada = null
                uriRecortePendiente = null
                ultimaImagenUri = null
            }
        )
    }
}

private fun crearUriCapturaPedido(context: Context, prefijo: String = "pedido_"): Uri? = runCatching {
    val directory = File(context.cacheDir, "capturas_pedidos").apply { mkdirs() }
    val photo = File.createTempFile(prefijo, ".jpg", directory)
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
}.getOrNull()

@Composable
private fun ImportarPedidosDialog(
    state: ImportacionUiState,
    onCamara: () -> Unit,
    onGaleria: () -> Unit,
    onReintentar: () -> Unit,
    onActualizar: (Int, com.rutalista.app.data.model.PedidoExtraido) -> Unit,
    onQuitar: (Int) -> Unit,
    onConfirmar: () -> Unit,
    onCerrar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Importar pedidos") },
        text = {
            when (state) {
                ImportacionUiState.Inicial -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Toma una foto para leerla directamente o elige una imagen de la galería para recortarla antes. El texto se procesa en este teléfono.")
                    Text("Para separar mejor los pedidos, escribe etiquetas como Nombre:, Dirección:, Teléfono: y Notas:", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onCamara, modifier = Modifier.fillMaxWidth()) { Text("Tomar foto") }
                    OutlinedButton(onClick = onGaleria, modifier = Modifier.fillMaxWidth()) { Text("Elegir de galería") }
                }
                ImportacionUiState.Analizando -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp)); Text("Leyendo el texto en este teléfono…")
                }
                ImportacionUiState.Geocodificando -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp)); Text("Buscando las direcciones…")
                }
                is ImportacionUiState.Error -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(state.mensaje, color = MaterialTheme.colorScheme.error)
                    if (state.permiteReintento) {
                        Text("La foto seleccionada se conserva para que puedas reintentar sin elegirla otra vez.")
                    } else {
                        Text("No envíes más solicitudes por ahora; revisa el uso del proyecto y espera a que se restablezca la cuota.")
                    }
                }
                is ImportacionUiState.Confirmada -> Text("Se agregaron ${state.cantidad} destinos a la ruta.")
                is ImportacionUiState.Revision -> Column(
                    modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Revisa los datos reconocidos. Puedes corregirlos antes de agregarlos a la ruta.")
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    state.pedidos.forEachIndexed { index, pedido ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(pedido.nombre, { onActualizar(index, pedido.copy(nombre = it)) }, label = { Text("Nombre") }, singleLine = true)
                                OutlinedTextField(pedido.direccion, { onActualizar(index, pedido.copy(direccion = it)) }, label = { Text("Dirección") })
                                OutlinedTextField(pedido.telefono, { onActualizar(index, pedido.copy(telefono = it)) }, label = { Text("Teléfono") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                                OutlinedTextField(pedido.notas, { onActualizar(index, pedido.copy(notas = it)) }, label = { Text("Notas") })
                                TextButton(onClick = { onQuitar(index) }) { Text("Quitar pedido") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is ImportacionUiState.Revision -> Button(onClick = onConfirmar) { Text("Confirmar destinos") }
                is ImportacionUiState.Confirmada -> Button(onClick = onCerrar) { Text("Listo") }
                is ImportacionUiState.Error -> if (state.permiteReintento) {
                    Button(onClick = onReintentar) { Text("Reintentar") }
                } else {
                    Button(onClick = onCerrar) { Text("Entendido") }
                }
                else -> TextButton(onClick = onCerrar) { Text("Cerrar") }
            }
        },
        dismissButton = {
            when (state) {
                is ImportacionUiState.Revision -> TextButton(onClick = onGaleria) { Text("Elegir otra foto") }
                is ImportacionUiState.Error -> if (state.permiteReintento) {
                    TextButton(onClick = onGaleria) { Text("Elegir otra foto") }
                }
                else -> Unit
            }
        }
    )
}

//  convierte metros a texto legible, por ejemplo "12,3 km".
private fun formatearDistancia(metros: Double): String =
    String.format(Locale.forLanguageTag("es-CO"), "%.1f km", metros / 1000.0)

// convierte segundos a minutos enteros, o a horas y minutos si pasa de 60.
private fun formatearDuracion(segundos: Double): String {
    val minutos = (segundos / 60.0).roundToInt()
    return if (minutos < 60) "$minutos min" else "${minutos / 60} h ${minutos % 60} min"
}
