package com.rutalista.app.data.remote

import com.rutalista.app.data.model.PedidoExtraido

internal object PedidoOcrParser {
    private val campoRegex = Regex(
        "(?:^|\\s)(nombre|cliente|destinatario|recibe|direcci[oó]n(?: de entrega)?|domicilio|dir|tel[eé]fono|tel|celular|m[oó]vil|notas?|observaciones|referencia)(?:\\s*[:=\\-]\\s*|\\s+(?=\\S)|$)",
        RegexOption.IGNORE_CASE
    )
    private val inicioPedidoRegex = Regex("^\\s*(?:pedido|entrega|ejemplo)\\s*(?:n(?:ro)?[º.]?\\s*)?#?\\d+\\s*[:.-]?\\s*", RegexOption.IGNORE_CASE)
    private val telefonoRegex = Regex("(?<!\\d)(?:\\+?57[\\s.-]?)?(?:\\d[\\s.-]?){10}(?!\\d)")
    private val indicadorDireccionRegex = Regex("\\b(calle|cll|carrera|cra|carrera|avenida|av\\.?|diagonal|diag\\.?|transversal|tv\\.?|manzana|mz\\.?)\\b|#", RegexOption.IGNORE_CASE)

    fun parsear(textoOcr: String): ResultadoOcr {
        val lineas = textoOcr.lineSequence()
            .map { it.replace(Regex("\\s+"), " ").trim().trim('|', '•', '·') }
            .filter(String::isNotBlank)
            .toList()
        if (lineas.isEmpty()) {
            return ResultadoOcr(emptyList(), "No se encontró texto legible. Prueba con una foto más clara y enfocada.")
        }

        val pedidos = mutableListOf<PedidoExtraido>()
        var actual = PedidoMutable()
        var encontroCamposEtiquetados = false
        val textoSinAsignar = mutableListOf<String>()
        var campoPendiente: String? = null

        fun guardarActual() {
            if (actual.tieneDatos()) pedidos += actual.construir()
            actual = PedidoMutable()
        }

        for (lineaOriginal in lineas) {
            val inicioPedido = inicioPedidoRegex.find(lineaOriginal)
            var linea = lineaOriginal
            if (inicioPedido != null) {
                guardarActual()
                campoPendiente = null
                linea = lineaOriginal.removeRange(inicioPedido.range).trim()
                if (linea.isBlank()) continue
            }

            val campos = campoRegex.findAll(linea).toList()
            if (campos.isNotEmpty()) {
                encontroCamposEtiquetados = true
                campos.forEachIndexed { indice, campo ->
                    val etiqueta = campo.groupValues[1].normalizarEtiqueta()
                    val inicioValor = campo.range.last + 1
                    val finValor = campos.getOrNull(indice + 1)?.range?.first ?: linea.length
                    val valor = linea.substring(inicioValor, finValor).trim(' ', ':', '=', '-', '|', ',')
                    if (etiqueta in setOf("nombre", "cliente", "destinatario", "recibe") && actual.nombre.isNotBlank()) {
                        guardarActual()
                    }
                    if (valor.isBlank()) campoPendiente = etiqueta
                    else {
                        actual.asignar(etiqueta, valor)
                        campoPendiente = null
                    }
                }
                continue
            }

            val pendiente = campoPendiente
            if (pendiente != null) {
                actual.asignar(pendiente, linea)
                campoPendiente = null
                continue
            }
            asignarLineaLibre(linea, actual, textoSinAsignar)
        }
        guardarActual()

        if (textoSinAsignar.isNotEmpty() && pedidos.isNotEmpty()) {
            val primero = pedidos.first()
            pedidos[0] = primero.copy(notas = listOf(primero.notas, textoSinAsignar.joinToString(" "))
                .filter(String::isNotBlank).joinToString(" | "))
        }

        return ResultadoOcr(
            pedidos = pedidos,
            advertencia = when {
                pedidos.isEmpty() -> "No se pudieron separar pedidos. Usa etiquetas como Nombre:, Dirección:, Teléfono: y Notas: en la nota."
                !encontroCamposEtiquetados -> "Los campos se organizaron por el texto reconocido. Revisa nombre y dirección antes de confirmar."
                else -> null
            }
        )
    }

    private fun asignarLineaLibre(linea: String, actual: PedidoMutable, sinAsignar: MutableList<String>) {
        val telefono = telefonoRegex.find(linea)
        val resto = if (telefono != null && actual.telefono.isBlank()) {
            actual.telefono = telefono.value.filter(Char::isDigit).takeLast(10)
            linea.replaceRange(telefono.range, "").trim(' ', '-', '|', ',', ';')
        } else linea
        if (resto.isBlank()) return
        when {
            actual.direccion.isBlank() && indicadorDireccionRegex.containsMatchIn(resto) -> actual.direccion = resto
            actual.nombre.isBlank() && !resto.contains(":") -> actual.nombre = resto
            actual.tieneDatos() -> actual.notas = listOf(actual.notas, resto).filter(String::isNotBlank).joinToString(" ")
            else -> sinAsignar += resto
        }
    }

    private fun String.normalizarEtiqueta(): String = lowercase()
        .replace('á', 'a').replace('é', 'e').replace('í', 'i').replace('ó', 'o').replace('ú', 'u')

    private class PedidoMutable {
        var nombre = ""
        var direccion = ""
        var telefono = ""
        var notas = ""

        fun tieneDatos() = nombre.isNotBlank() || direccion.isNotBlank() || telefono.isNotBlank() || notas.isNotBlank()

        fun asignar(etiqueta: String, valor: String) {
            when (etiqueta) {
                "nombre", "cliente", "destinatario", "recibe" -> nombre = valor
                "direccion", "direccion de entrega", "domicilio", "dir" -> direccion = valor
                "telefono", "tel", "celular", "movil" -> telefono = valor
                "nota", "notas", "observaciones", "referencia" -> notas = valor
            }
        }

        fun construir() = PedidoExtraido(nombre, direccion, telefono, notas)
    }
}
