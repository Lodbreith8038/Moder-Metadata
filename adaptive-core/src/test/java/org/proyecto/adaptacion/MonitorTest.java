package org.proyecto.adaptacion;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Las dos métricas: latencia media y tasa de error, sobre una ventana de resultados recientes. */
class MonitorTest {

    private static Resultado<String> bien(long ms) {
        return new Resultado<>("ok", "prueba", ms, null);
    }

    private static Resultado<String> mal(long ms) {
        return new Resultado<>(null, "prueba", ms, "falló");
    }

    @Test
    void calculaLatenciaMediaYTasaDeError() {
        Monitor<String> monitor = new Monitor<>(5, Resultado::tieneError);
        monitor.registrar(bien(100));
        monitor.registrar(bien(200));
        monitor.registrar(mal(300));
        monitor.registrar(bien(400));

        Contexto c = monitor.contexto();
        assertEquals(250, c.latenciaMediaMs(), 0.001);
        assertEquals(0.25, c.tasaError(), 0.001);
        assertEquals(25, c.porcentajeError(), 0.001);
        assertEquals(4, c.muestras());
    }

    @Test
    void laVentanaOlvidaLoAntiguo() {
        Monitor<String> monitor = new Monitor<>(2, Resultado::tieneError);
        monitor.registrar(mal(1000));     // se olvidará
        monitor.registrar(bien(10));
        monitor.registrar(bien(20));

        Contexto c = monitor.contexto();
        assertEquals(15, c.latenciaMediaMs(), 0.001);
        assertEquals(0, c.tasaError(), 0.001);
        assertEquals(2, c.muestras());
    }
}
