package com.rutalista.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rutalista.app.data.model.Direccion
import com.rutalista.app.ui.components.MapaSeleccionDialog
import com.rutalista.app.ui.theme.AccentYellow
import com.rutalista.app.ui.theme.PrimaryNavy
import com.rutalista.app.ui.theme.SoftBlueBg
import com.rutalista.app.ui.theme.SurfaceLight
import com.rutalista.app.ui.theme.TextMuted
import java.util.Locale

/**
 * Vista de revisiÃ³n de pedidos.
 * Permite reorganizar manualmente el orden de las paradas usando botones de subir/bajar.
 */
@Composable
fun ReviewScreen(
    pedidos: List<Direccion>,
    onQuitar: (Direccion) -> Unit,
    modifier: Modifier = Modifier,
    onMoverArriba: (Int) -> Unit = {},
    onMoverAbajo: (Int) -> Unit = {},
    onReemplazarDestino: ((Int, Direccion) -> Unit)? = null,
    onGeocodificarRequest: ((Double, Double, (Direccion) -> Unit) -> Unit)? = null,
    onContinuar: () -> Unit,
    onVolverInicio: (() -> Unit)? = null,
    nextLabel: String = "Ver Resumen de Jornada"
) {
    var pedidoAQuitar by remember { mutableStateOf<Direccion?>(null) }
    var indexSeleccionadoMapa by remember { mutableStateOf<Int?>(null) }

    Scaffold(
        modifier = modifier,
        containerColor = SoftBlueBg,
        bottomBar = {
            ReviewBottomBar(
                nextLabmzó­¢G§²ÚîÆ­yÕÉÑ¥…±ÉÉ…¹•µ•¹Ğ€ôÉÉ…¹•µ•¹Ğ¹ÍÁ…•‘	ä à¹‘À¤¤ì4(€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€=ÕÑ±¥¹•‘Q•áÑ¥•±¡Á•‘¥‘¼¹¹½µ‰É”°ì½¹ÑÕ…±¥é…È¡¥¹‘•à°Á•‘¥‘¼¹½Áä¡¹½µ‰É”€ô¥Ğ¤¤ô°±…‰•°€ôìQ•áĞ ‰9½µ‰É”ˆ¤ô°Í¥¹±•1¥¹”€ôÑÉÕ”¤4(€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€=ÕÑ±¥¹•‘Q•áÑ¥•±¡Á•‘¥‘¼¹‘¥É•¥½¸°ì½¹ÑÕ…±¥é…È¡¥¹‘•à°Á•‘¥‘¼¹½Áä¡‘¥É•¥½¸€ô¥Ğ¤¤ô°±…‰•°€ôìQ•áĞ ‰¥É•§Í¸ˆ¤ô¤4(€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€=ÕÑ±¥¹•‘Q•áÑ¥•±¡Á•‘¥‘¼¹Ñ•±•™½¹¼°ì½¹ÑÕ…±¥é…È¡¥¹‘•à°Á•‘¥‘¼¹½Áä¡Ñ•±•™½¹¼€ô¥Ğ¤¤ô°±…‰•°€ôìQ•áĞ ‰Q•³¥™½¹¼ˆ¤ô°­•å‰½…É‘=ÁÑ¥½¹Ì€ô-•å‰½…É‘=ÁÑ¥½¹Ì¡­•å‰½…É‘QåÁ”€ô-•å‰½…É‘QåÁ”¹A¡½¹”¤°Í¥¹±•1¥¹”€ôÑÉÕ”¤4(€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€=ÕÑ±¥¹•‘Q•áÑ¥•±¡Á•‘¥‘¼¹¹½Ñ…Ì°ì½¹ÑÕ…±¥é…È¡¥¹‘•à°Á•‘¥‘¼¹½Áä¡¹½Ñ…Ì€ô¥Ğ¤¤ô°±…‰•°€ôìQ•áĞ ‰9½Ñ…Ìˆ¤ô¤4(€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€Q•áÑ	ÕÑÑ½¸¡½¹±¥¬€ôì½¹EÕ¥Ñ…È¡¥¹‘•à¤ô¤ìQ•áĞ ‰EÕ¥Ñ…ÈÁ•‘¥‘¼ˆ¤ô4(€€€€€€€€€€€€€€€€€€€€€€€€€€€ô4(€€€€€€€€€€€€€€€€€€€€€€€ô4(€€€€€€€€€€€€€€€€€€€ô4(€€€€€€€€€€€€€€€ô4(€€€€€€€€€€€ô4(€€€€€€€ô°4(€€€€€€€½¹™¥Éµ	ÕÑÑ½¸€ôì4(€€€€€€€€€€€İ¡•¸€¡ÍÑ…Ñ”¤ì4(€€€€€€€€€€€€€€€¥Ì%µÁ½ÉÑ…¥½¹U¥MÑ…Ñ”¹I•Ù¥Í¥½¸€´ø	ÕÑÑ½¸¡½¹±¥¬€ô½¹½¹™¥Éµ…È¤ìQ•áĞ ‰½¹™¥Éµ…È‘•ÍÑ¥¹½Ìˆ¤ô4(€€€€€€€€€€€€€€€¥Ì%µÁ½ÉÑ…¥½¹U¥MÑ…Ñ”¹½¹™¥Éµ…‘„€´ø	ÕÑÑ½¸¡½¹±¥¬€ô½¹•ÉÉ…È¤ìQ•áĞ ‰1¥ÍÑ¼ˆ¤ô4(€€€€€€€€€€€€€€€•±Í”€´øQ•áÑ	ÕÑÑ½¸¡½¹±¥¬€ô½¹•ÉÉ…È¤ìQ•áĞ ‰•ÉÉ…Èˆ¤ô4(€€€€€€€€€€€ô4(€€€€€€€ô°4(€€€€€€€‘¥Íµ¥ÍÍ	ÕÑÑ½¸€ôì4(€€€€€€€€€€€İ¡•¸€¡ÍÑ…Ñ”¤ì4(€€€€€€€€€€€€€€€¥Ì%µÁ½ÉÑ…¥½¹U¥MÑ…Ñ”¹I•Ù¥Í¥½¸°¥Ì%µÁ½ÉÑ…¥½¹U¥MÑ…Ñ”¹ÉÉ½È€´øQ•áÑ	ÕÑÑ½¸¡½¹±¥¬€ô½¹…±•É¥„¤ìQ•áĞ ‰±•¥È½ÑÉ„™½Ñ¼ˆ¤ô4(€€€€€€€€€€€€€€€•±Í”€´øU¹¥Ğ4(€€€€€€€€€€€ô4(€€€€€€€ô4(€€€€¤4)ô4(4(¼¼€½¹Ù¥•ÉÑ”µ•ÑÉ½Ì„Ñ•áÑ¼±•¥‰±”°Á½È•©•µÁ±¼€ˆÄÈ°Ì­´ˆ¸4)ÁÉ¥Ù…Ñ”™Õ¸™½Éµ…Ñ•…É¥ÍÑ…¹¥„¡µ•ÑÉ½Ìè½Õ‰±”¤èMÑÉ¥¹œ€ô4(€€€MÑÉ¥¹œ¹™½Éµ…Ğ¡1½…±”¹™½É1…¹Õ…•Q…œ ‰•Ìµ<ˆ¤°€ˆ”¸Å˜­´ˆ°µ•ÑÉ½Ì€¼€ÄÀÀÀ¸À¤4(4(¼¼½¹Ù¥•ÉÑ”Í•Õ¹‘½Ì„µ¥¹ÕÑ½Ì•¹Ñ•É½Ì°¼„¡½É…Ìäµ¥¹ÕÑ½ÌÍ¤Á…Í„‘”€ØÀ¸4)ÁÉ¥Ù…Ñ”™Õ¸™½Éµ…Ñ•…ÉÕÉ…¥½¸¡Í•Õ¹‘½Ìè½Õ‰±”¤èMÑÉ¥¹œì4(€€€Ù…°µ¥¹ÕÑ½Ì€ô€¡Í•Õ¹‘½Ì€¼€ØÀ¸À¤¹É½Õ¹‘Q½%¹Ğ ¤4(€€€É•ÑÕÉ¸¥˜€¡µ¥¹ÕÑ½Ì€ğ€ØÀ¤€ˆ‘µ¥¹ÕÑ½Ìµ¥¸ˆ•±Í”€ˆ‘íµ¥¹ÕÑ½Ì€¼€ØÁô €‘íµ¥¹ÕÑ½Ì€”€ØÁôµ¥¸ˆ4)ô4(