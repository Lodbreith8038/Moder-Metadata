package org.proyecto.analisis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.proyecto.Archivos;

import static org.junit.jupiter.api.Assertions.*;

/** Comprueba que cada formato se reconoce por sus bytes y que se detectan las pistas de IA. */
class AnalizadoresTest {

    private final RegistroAnalizadores registro = new RegistroAnalizadores();

    @ParameterizedTest(name = "{0} se reconoce como {1}")
    @CsvSource({
            "ia.png, PNG", "normal.jpg, JPG", "libreoffice.pdf, PDF",
            "informe.docx, OFFICE", "expo.pptx, OFFICE", "notas.xlsx, OFFICE",
            "renombrada.jpg, PNG"      // se llama .jpg pero por dentro es PNG: manda la firma, no el nombre
    })
    void reconoceElFormatoPorSuFirma(String archivo, String formato) {
        ResultadoAnalisis r = registro.analizar(Archivos.de(archivo));
        assertFalse(r.tieneError(), () -> "No debería fallar: " + r.error());
        assertEquals(formato, r.formato());
    }

    @ParameterizedTest(name = "{0} tiene evidencia de IA")
    @CsvSource({
            "ia.png, Stable Diffusion",
            "ia.jpg, Midjourney",
            "informe.docx, ChatGPT"
    })
    void detectaPistasDeIA(String archivo, String palabra) {
        ResultadoAnalisis r = registro.analizar(Archivos.de(archivo));
        assertTrue(r.veredicto().hayEvidencia());
        assertTrue(r.veredicto().pistas().stream().anyMatch(p -> p.contains(palabra)), r.veredicto().pistas()::toString);
        assertFalse(r.veredicto().sospechosos().isEmpty(), "Debe decir qué metadato delata la IA");
    }

    @Test
    void sinPistasNoHayEvidencia() {
        assertFalse(registro.analizar(Archivos.de("normal.png")).veredicto().hayEvidencia());
    }

    @Test
    void archivoDanadoDaErrorPeroConservaSuFormato() {
        ResultadoAnalisis r = registro.analizar(Archivos.de("danado.jpg"));
        assertTrue(r.tieneError());
        assertEquals("JPG", r.formato());
    }
}
