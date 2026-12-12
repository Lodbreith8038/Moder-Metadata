package org.proyecto.estrategias;

import org.proyecto.adaptacion.EstrategiaBase;
import org.proyecto.analisis.Metadato;
import org.proyecto.analisis.RegistroAnalizadores;
import org.proyecto.analisis.ResultadoAnalisis;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Estrategia Java B: prioriza la seguridad y la explicación de los fallos.
 *
 * Antes de analizar comprueba que el archivo se pueda leer y no esté vacío, y después
 * revisa que tenga la marca de cierre de su formato. Un archivo al que le falta el final
 * casi siempre está cortado (descarga interrumpida, copia a medias). El sistema la elige
 * cuando muchos archivos fallan, para decirle al usuario por qué.
 */
public class LecturaSegura extends EstrategiaBase<File, ResultadoAnalisis> {

    private static final String GRUPO = "Integridad";
    private static final String COMPLETO = "Completo: tiene la marca de cierre de su formato";
    private static final int BYTES_FINALES = 64 * 1024;   // la marca de cierre está en los últimos bytes

    private final RegistroAnalizadores registro = new RegistroAnalizadores();

    @Override
    public String id() {
        return "segura";
    }

    @Override
    protected ResultadoAnalisis procesar(File archivo) throws IOException {
        if (!archivo.isFile() || !archivo.canRead()) throw new IOException("No se puede leer el archivo");
        if (archivo.length() == 0) throw new IOException("El archivo está vacío");

        ResultadoAnalisis resultado = registro.analizar(archivo);
        String estado = revisarCierre(archivo, resultado.formato());
        return resultado.conDatosExtra(List.of(new Metadato(GRUPO, "Estado", estado)));
    }

    /** Cada formato termina con una marca conocida; si no está, el archivo está incompleto. */
    private static String revisarCierre(File archivo, String formato) throws IOException {
        String fin = new String(leerFinal(archivo), StandardCharsets.ISO_8859_1);
        return switch (formato) {
            case "PNG" -> fin.contains("IEND") ? COMPLETO : "Incompleto: falta el bloque final IEND";
            case "JPG" -> fin.contains("ÿÙ") ? COMPLETO : "Incompleto: falta la marca final FF D9";
            case "PDF" -> fin.contains("%%EOF") ? COMPLETO : "Incompleto: falta la marca final %%EOF";
            case "OFFICE" -> fin.contains("PK\u0005\u0006") ? COMPLETO : "Incompleto: falta el índice final del ZIP";
            default -> "No se pudo comprobar: no se reconoce el formato";
        };
    }

    private static byte[] leerFinal(File archivo) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            int cuantos = (int) Math.min(BYTES_FINALES, raf.length());
            byte[] bytes = new byte[cuantos];
            raf.seek(raf.length() - cuantos);
            raf.readFully(bytes);
            return bytes;
        }
    }
}
