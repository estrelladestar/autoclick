package com.example.autoclick

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReglasGuionTest {
    @Test fun idDeReel() = assertEquals("ABC_123", ReglasGuion.idPublicacion("https://www.instagram.com/reel/ABC_123/?igsh=x"))
    @Test fun idDePublicacion() = assertEquals("XyZ", ReglasGuion.idPublicacion("https://instagram.com/p/XyZ/"))
    @Test fun sinIdSiNoEsPublicacion() = assertNull(ReglasGuion.idPublicacion("https://instagram.com/perfil/"))
    @Test fun describeSinMenciones() = assertEquals("sin menciones (solo frase)", ReglasGuion.describirMenciones(0, false))
    @Test fun describeUnaMencion() = assertEquals("1 mención con frase", ReglasGuion.describirMenciones(1, true))
    @Test fun describeVarias() = assertEquals("3 menciones sin frase", ReglasGuion.describirMenciones(3, false))
    @Test fun pasoDeEnlace() = assertEquals("Abrir el enlace de la publicación", ReglasGuion.pasoEnTexto("enlace"))
    @Test fun pasoDeEscribir() = assertEquals("Escribir un comentario con 2 menciones sin frase", ReglasGuion.pasoEnTexto("escribir menciones 2 sinfrase"))

    @Test fun cambioDeEnlace() {
        assertEquals(3, ReglasGuion.turnoEnlace(0, 3, 4))
        assertEquals(0, ReglasGuion.turnoEnlace(1, 3, 4))
        assertEquals(1, ReglasGuion.turnoEnlace(1, 4, 4))
        assertEquals(0, ReglasGuion.turnoEnlace(2, 7, 4))
    }

    @Test fun diasParaElSorteo() {
        assertEquals(2L, ReglasGuion.diasHasta("2026-12-30", "2027-01-01"))
        assertEquals(0L, ReglasGuion.diasHasta("2026-12-15", "2026-12-15"))
        assertNull(ReglasGuion.diasHasta("2026-12-15", "mal"))
    }
}
