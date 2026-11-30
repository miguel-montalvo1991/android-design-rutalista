package com.rutalista.app.data.remote

import com.rutalista.app.data.model.PedidoExtraido

internal object PedidoOcrParser {
    private val campoRegex = Regex(
        "(?:^|\\s)(nombre|cliente|destinatario|recibe|direcci[oó]n(?: de entrega)?|domicilio|dir|tel[eé]fono|tel|celular|m[oó]vil|notas?|observaciones|referencia)\\s*[:=\\-]\\s*",
        RegexOption.IGNORE_CASE
    )
    private val inicioPedidoRegex = Regex("^\\s*(pedido|entrega)\\s*(?:n(?:ro)?[º.]?\\s*)?#?\\d+\\s*[:.-]?\\s*$", RegexOption.IGNORE_CASE)
    private val telefonoRegex = Regex("(?:\\+?57\\s*)?3\\d{9}")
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

        fun guardarActual() {
            if (actual.tieneDatos()) pedidos += actual.construir()
            actual = PedidoMutable()
        }

        for (linea in lineas) {
            if (inicioPedidoRegex.matches(linea)) {
                guardarActual()
                continue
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
                    actual.asignar(etiqueta, valor)
                }
                continue
            }

            val telefono = telefonoRegex.find(linea)
            if (telefono != null && actual.telefono.isBlank()) {
                actual.telefono = telefono.value.trim()
                val resto = linea.replaceRange(telefono.range, "").trim(' ', '-', '|', ',')
                if (resto.isNotBlank()) asignarLineaLibre(resto, actual, textoSinAsignar)
                continue
            }
            asignarLineaLibre(linea, actual, textoSinAsignar)
        }
        guardarActual()

        if (!encontroCamposEtiquetados) {
            val textoCompleto = (textoSinAsignar + pedidos.flatMap { listOf(it.nombre, it.direccion, it.telefono, it.notas) })
                .filter(String::isNotBlank)
                .joinToString("\n")
                .ifBlank { lineas.joinToString("\n") }
            return ResultadoOcr(
                pedidos = listOf(PedidoExtraido(notas = textoCompleto)),
                advertencia = "El OCR leyó el texto, pero no encontró etiquetas de campos. Completa el nombre y la dirección; el texto reconocido queda en Notas para que puedas consultarlo."
            )
        }

        if (textoSinAsignar.isNotEmpty() && pedidos.isNotEmpty()) {
            val primero = pedidos.first()
            pedidos[0] = primero.copy(notas = listOf(primero.notas, textoSinAsignar.joinToString(" "))
                .filter(String::isNotBlank).joinToString(" | "))
        }

        return ResultadoOcr(
            pedidos = pedidos,
            advertencia = if (pedidos.isEmpty()) "No se pudieron separar pedidos. Usa etiquetas como Nombre:, Dirección:, Teléfono: y Notas: en la nota." else null
        )
    }

    private fun asignarLineaLibre(linea: String, actual: PedidoMutable, sinAsignar: MutableList<String>) {
        when {
            actual.direccion.isBlank() && indicadorDireccionRegex.containsMatchIn(linea) -> actual.direccion = linea
            actual.nombre.isBlank() && !linea.contains(":") -> actual.nombre = linea
            actual.tieneDatos() -> actual.notas = listOf(actual.notas, linea).filter(String::isNotBlank).joinToString(" ")
            else -> sinAsignar += linea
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
