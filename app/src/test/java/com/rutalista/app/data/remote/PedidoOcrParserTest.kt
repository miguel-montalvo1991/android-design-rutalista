package com.rutalista.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PedidoOcrParserTest {
    @Test
    fun separaCamposEtiquetadosEnVariosPedidos() {
        val resultado = PedidoOcrParser.parsear(
            """
            Pedido 1
            Nombre: Prueba Uno
            Dirección: Calle 48 # 73-10, Medellín, Antioquia
            Teléfono: 0000000000
            Notas: Entregar en recepción
            Pedido 2
            Nombre: Prueba Dos
            Dirección: Carrera 52 con Calle 52, Medellín, Antioquia
            Teléfono: 0000000000
            Notas: Entregar en la entrada
            """.trimIndent()
        )

        assertEquals(2, resultado.pedidos.size)
        assertEquals("Prueba Uno", resultado.pedidos[0].nombre)
        assertEquals("Calle 48 # 73-10, Medellín, Antioquia", resultado.pedidos[0].direccion)
        assertEquals("0000000000", resultado.pedidos[0].telefono)
        assertEquals("Entregar en recepción", resultado.pedidos[0].notas)
        assertEquals("Prueba Dos", resultado.pedidos[1].nombre)
        assertEquals("Entregar en la entrada", resultado.pedidos[1].notas)
    }

    @Test
    fun organizaCamposAunqueOcrOmitaDosPuntos() {
        val resultado = PedidoOcrParser.parsear(
            """
            Pedido 1 Nombre Prueba Uno
            Dirección Calle 48 # 73-10, Medellín, Antioquia
            Teléfono 0000000000
            Notas Entregar en recepción
            """.trimIndent()
        )

        assertEquals(1, resultado.pedidos.size)
        assertEquals("Prueba Uno", resultado.pedidos.single().nombre)
        assertEquals("Calle 48 # 73-10, Medellín, Antioquia", resultado.pedidos.single().direccion)
        assertEquals("0000000000", resultado.pedidos.single().telefono)
        assertEquals("Entregar en recepción", resultado.pedidos.single().notas)
        assertTrue(resultado.advertencia.isNullOrBlank())
    }

    @Test
    fun infiereCamposBasicosCuandoOcrPierdeTodasLasEtiquetas() {
        val resultado = PedidoOcrParser.parsear(
            """
            Prueba Uno
            Calle 48 # 73-10, Medellín, Antioquia
            3001234567
            Entregar en recepción
            """.trimIndent()
        )

        val pedido = resultado.pedidos.single()
        assertEquals("Prueba Uno", pedido.nombre)
        assertEquals("Calle 48 # 73-10, Medellín, Antioquia", pedido.direccion)
        assertEquals("3001234567", pedido.telefono)
        assertEquals("Entregar en recepción", pedido.notas)
        assertTrue(resultado.advertencia.orEmpty().contains("Revisa nombre y dirección"))
    }

    @Test
    fun separaLosEjemplosDelFormatoCompartidoConCelular() {
        val resultado = PedidoOcrParser.parsear(
            """
            Ejemplo 1
            • Nombre: Carlos Andrés Gómez
            • Dirección: Calle 30A #76-45, Belén, Medellín
            • Celular: 310 456 7821
            Ejemplo 2
            • Nombre: María Fernanda Ríos
            • Dirección: Carrera 43A #14-20, El Poblado, Medellín
            • Celular: 315 902 3346
            Ejemplo 3
            • Nombre: Juan Esteban Restrepo
            • Dirección: Circular 4 #70-15, Laureles, Medellín
            • Celular: 300 128 9654
            Ejemplo 4
            • Nombre: Laura Valentina Zapata
            • Dirección: Calle 50 #45-30, Centro, Medellín
            • Celular: 320 774 1189
            """.trimIndent()
        )

        assertEquals(4, resultado.pedidos.size)
        assertEquals("Carlos Andrés Gómez", resultado.pedidos[0].nombre)
        assertEquals("Calle 30A #76-45, Belén, Medellín", resultado.pedidos[0].direccion)
        assertEquals("310 456 7821", resultado.pedidos[0].telefono)
        assertEquals("María Fernanda Ríos", resultado.pedidos[1].nombre)
        assertEquals("315 902 3346", resultado.pedidos[1].telefono)
        assertEquals("Juan Esteban Restrepo", resultado.pedidos[2].nombre)
        assertEquals("300 128 9654", resultado.pedidos[2].telefono)
        assertEquals("Laura Valentina Zapata", resultado.pedidos[3].nombre)
        assertEquals("320 774 1189", resultado.pedidos[3].telefono)
        assertTrue(resultado.advertencia.isNullOrBlank())
    }
}
