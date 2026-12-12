package org.proyecto.estrategias;

import org.junit.jupiter.api.Test;
import org.proyecto.Archivos;
import org.proyecto.adaptacion.Estrategia;
import org.proyecto.adaptacion.Resultado;
import org.proyecto.analisis.Metadato;
import org.proyecto.analisis.ResultadoAnalisis;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/** Las tres implementaciones del contrato hacen el mismo trabajo, cada una a su manera. */
class EstrategiasTest {

    private static String valor(Resultado<ResultadoAnalisis> r, String clave) {
        return r.valor().metadatos().stream().filter(m -> m.clave().equals(clave))
                .map(Metadato::valor).findFirst().orElse(null);
    }

    @Test
    void lasTresCumplenElMismoContrato() {
        Estrategia<File, ResultadoAnalisis>[] todas = new Estrategia[]{new LecturaRapida(), new LecturaSegura(), new LecturaPrecisa()};
        for (Estrategia<File, ResultadoAnalisis> e : todas) {
            Resultado<ResultadoAnalisis> r = e.ejecutar(Archivos.de("ia.png"));
            assertFalse(r.tieneError(), e.id());
            assertEquals(e.id(), r.estrategia());
            assertTrue(r.valor().veredicto().hayEvidencia(), e.id());
        }
    }

    @Test
    void laPrecisaDeScalaAnadeHuellaExtensionYProbabilidad() {
        Resultado<ResultadoAnalisis> r = new LecturaPrecisa().ejecutar(Archivos.de("ia.png"));
        assertEquals(64, valor(r, "Huella SHA-256").length());
        assertEquals("Coincide con el contenido", valor(r, "Extensión"));
        assertEquals("95 %", valor(r, "Probabilidad de IA"));
    }
}
