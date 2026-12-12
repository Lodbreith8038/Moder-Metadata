package org.proyecto.analisis;

import org.junit.jupiter.api.Test;
import org.proyecto.Archivos;

import static org.junit.jupiter.api.Assertions.*;

/** "Creado con", fecha de creación y "¿modificado?" a partir de los metadatos. */
class ResumenOrigenTest {

    private final RegistroAnalizadores registro = new RegistroAnalizadores();

    private ResumenOrigen resumenDe(String archivo) {
        return ResumenOrigen.de(registro.analizar(Archivos.de(archivo)).metadatos());
    }

    @Test
    void fotoDeCamaraSinEditar() {
        ResumenOrigen r = resumenDe("foto_camara.jpg");
        assertEquals("Cámara Canon EOS R6", r.creadoCon());
        assertEquals("2026-11-05 14:30:00", r.fechaCreacion());
        assertFalse(r.modificado());
    }

    @Test
    void fotoEditadaConPhotoshop() {
        ResumenOrigen r = resumenDe("foto_editada.jpg");
        assertTrue(r.modificado());
        assertTrue(r.modificadoCon().contains("Photoshop"));
    }
}
