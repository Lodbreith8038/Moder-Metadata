package org.proyecto.adaptacion;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.proyecto.analisis.ResultadoAnalisis;

import java.io.File;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Los tres escenarios de la consigna con la configuración real (config/adaptacion.json).
 * Las tres estrategias se crean con Reflection, incluida la de Scala.
 */
class SelectorEstrategiaTest {

    private static SelectorEstrategia<File, ResultadoAnalisis> selector;

    @BeforeAll
    static void cargar() throws IOException {
        selector = new SelectorEstrategia<>(ConfiguracionAdaptativa.cargar());
    }

    private static String elegida(double latencia, double tasaError, int muestras) {
        return selector.elegir(new Contexto(latencia, tasaError, muestras)).estrategia().id();
    }

    @Test
    void escenarioNormalUsaLaPrecisaDeScala() {
        assertEquals("precisa", elegida(5, 0, 5));
        assertEquals("org.proyecto.estrategias.LecturaPrecisa",
                selector.elegir(new Contexto(5, 0, 5)).estrategia().getClass().getName());
    }

    @Test
    void escenarioLatenciaAltaUsaLaRapida() {
        assertEquals("rapida", elegida(150, 0, 5));
    }

    @Test
    void escenarioMuchosErroresUsaLaSegura() {
        assertEquals("segura", elegida(5, 0.2, 5));
    }
}
