package org.proyecto.estrategias;

import org.proyecto.adaptacion.EstrategiaBase;
import org.proyecto.analisis.RegistroAnalizadores;
import org.proyecto.analisis.ResultadoAnalisis;

import java.io.File;

/**
 * Estrategia Java A: prioriza la velocidad.
 *
 * Hace solo el análisis normal, que lee los bloques de metadatos y se salta los píxeles
 * o las páginas. Nunca recorre el archivo entero, así que su tiempo casi no depende
 * del tamaño. El sistema la elige cuando la latencia sube (lotes grandes o archivos pesados).
 */
public class LecturaRapida extends EstrategiaBase<File, ResultadoAnalisis> {

    private final RegistroAnalizadores registro = new RegistroAnalizadores();

    @Override
    public String id() {
        return "rapida";
    }

    @Override
    protected ResultadoAnalisis procesar(File archivo) {
        return registro.analizar(archivo);
    }
}
