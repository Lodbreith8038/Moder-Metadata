package org.proyecto.adaptacion;

import org.junit.jupiter.api.Test;
import org.proyecto.Archivos;
import org.proyecto.analisis.ResultadoAnalisis;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** El ciclo completo con archivos reales: el sistema cambia de estrategia solo. */
class MotorAdaptativoTest {

    private static MotorAdaptativo<File, ResultadoAnalisis> motor(ConfiguracionAdaptativa config) {
        return new MotorAdaptativo<>(config, r -> r.tieneError() || r.valor().tieneError());
    }

    private static List<String> procesar(MotorAdaptativo<File, ResultadoAnalisis> motor, String... archivos) {
        List<String> usadas = new ArrayList<>();
        for (String a : archivos) usadas.add(motor.procesar(Archivos.de(a)).resultado().estrategia());
        return usadas;
    }

    @Test
    void conArchivosDanadosCambiaALaSegura() throws IOException {
        var m = motor(ConfiguracionAdaptativa.cargar());
        List<String> usadas = procesar(m, "normal.png", "ia.jpg", "danado.jpg", "roto.pdf", "danado.jpg", "normal.jpg");
        assertEquals("precisa", usadas.get(0));
        assertEquals("segura", usadas.get(usadas.size() - 1), usadas::toString);
    }
}
