package org.proyecto.edicion;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.proyecto.Archivos;
import org.proyecto.analisis.RegistroAnalizadores;
import org.proyecto.analisis.ResultadoAnalisis;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** La copia sin rastros de IA: el original no cambia y la copia ya no delata la IA. */
class EditorMetadatosTest {

    private final RegistroAnalizadores registro = new RegistroAnalizadores();

    @TempDir
    Path carpeta;

    @ParameterizedTest(name = "{0}: la copia ya no tiene rastros de IA")
    @ValueSource(strings = {"ia.png", "ia.jpg", "informe.docx"})
    void quitaLosRastrosSinTocarElOriginal(String nombre) throws IOException {
        File original = Archivos.copiarA(carpeta, nombre);
        byte[] antes = Files.readAllBytes(original.toPath());

        File copia = EditorMetadatos.quitarRastrosDeIA(registro.analizar(original));

        assertTrue(copia.getName().contains("_sin_ia"));
        assertArrayEquals(antes, Files.readAllBytes(original.toPath()), "El original no debe cambiar");
        ResultadoAnalisis nuevo = registro.analizar(copia);
        assertFalse(nuevo.tieneError());
        assertFalse(nuevo.veredicto().hayEvidencia(), nuevo.veredicto().pistas()::toString);
    }

    @Test
    void noModificaUnArchivoSinIA() {
        File original = Archivos.copiarA(carpeta, "normal.png");
        var e = assertThrows(IOException.class, () -> EditorMetadatos.quitarRastrosDeIA(registro.analizar(original)));
        assertTrue(e.getMessage().contains("no tiene rastros"));
    }
}
