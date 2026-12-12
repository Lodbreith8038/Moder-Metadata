package org.proyecto.adaptacion;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Reflection: descubrir, validar y construir; y rechazar lo que no cumple el contrato. */
class CargadorEstrategiasTest {

    @Test
    void creaLasTresEstrategiasPorSuNombre() {
        assertEquals("rapida", CargadorEstrategias.crear("org.proyecto.estrategias.LecturaRapida").id());
        assertEquals("segura", CargadorEstrategias.crear("org.proyecto.estrategias.LecturaSegura").id());
        assertEquals("precisa", CargadorEstrategias.crear("org.proyecto.estrategias.LecturaPrecisa").id());   // Scala
    }

    @Test
    void rechazaUnaClaseQueNoExiste() {
        var e = assertThrows(IllegalArgumentException.class, () -> CargadorEstrategias.crear("org.proyecto.NoExiste"));
        assertTrue(e.getMessage().contains("No existe"));
    }

    @Test
    void rechazaUnaClaseQueNoCumpleElContrato() {
        var e = assertThrows(IllegalArgumentException.class, () -> CargadorEstrategias.crear("java.lang.String"));
        assertTrue(e.getMessage().contains("no implementa"));
    }
}
