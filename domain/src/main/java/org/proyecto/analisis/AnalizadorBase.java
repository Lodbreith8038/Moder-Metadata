package org.proyecto.analisis;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Clase padre de todos los lectores de formato (PNG, JPG, PDF, Office...).
 *
 * Todos los formatos se parecen en dos cosas:
 *   1. Se reconocen por los primeros bytes del archivo (su "firma").
 *   2. Se leen bloque por bloque, cada uno a su manera.
 *
 * Lo que es igual para todos se escribe una sola vez aquí. Cada hijo solo dice
 * cuál es su firma y cómo recorre sus bloques. Añadir un formato nuevo es
 * crear una clase hija; no hay que tocar las demás.
 */
public abstract class AnalizadorBase implements Analizador {

    /** Bytes con los que empieza todo archivo de este formato. */
    protected abstract byte[] firma();

    /** Recorre el archivo y va añadiendo a "datos" todo lo que encuentra. */
    protected abstract void leerContenido(File archivo, List<Metadato> datos) throws IOException;

    /** Igual para todos los formatos: compara los primeros bytes con la firma. */
    @Override
    public boolean reconoce(byte[] cabecera) {
        byte[] f = firma();
        return cabecera.length >= f.length && Arrays.equals(Arrays.copyOf(cabecera, f.length), f);
    }

    /**
     * Pasos fijos de cualquier análisis. Es final para que ningún hijo se los salte.
     * Si el archivo está cortado, se devuelve lo que se alcanzó a leer con un aviso.
     * Cualquier otro error se deja pasar: RegistroAnalizadores lo marca como "no se pudo leer"
     * (y así luego se puede contar cuántos archivos fallan).
     */
    @Override
    public final List<Metadato> analizar(File archivo) throws IOException {
        List<Metadato> datos = new ArrayList<>();
        try {
            leerContenido(archivo, datos);
        } catch (EOFException e) {
            datos.add(new Metadato("Aviso", formato(), "El archivo termina antes de tiempo (está incompleto)"));
        }
        return datos;
    }

    // ------------------------------------------------------------ ayudas para leer bytes

    /** Junta 4 bytes en un número entero, el primero es el más importante ("big-endian"). */
    protected static int leerEntero(byte[] c, int pos) {
        return ((c[pos] & 0xFF) << 24) | ((c[pos + 1] & 0xFF) << 16)
             | ((c[pos + 2] & 0xFF) << 8) | (c[pos + 3] & 0xFF);
    }

    /** Posición del primer byte 0 a partir de "desde", o -1 si no hay. Separa textos en muchos formatos. */
    protected static int buscarCero(byte[] c, int desde) {
        for (int i = desde; i < c.length; i++) if (c[i] == 0) return i;
        return -1;
    }

    /**
     * Descomprime datos zlib ("Deflate"), la compresión que usan PNG y PDF.
     * "maximo" protege contra archivos trampa que ocupan poco pero crecen muchísimo al descomprimir.
     */
    protected static byte[] descomprimir(byte[] comprimido, int maximo) throws IOException {
        Inflater inflater = new Inflater();
        inflater.setInput(comprimido);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        try {
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break;
                salida.write(buffer, 0, n);
                if (salida.size() > maximo) throw new IOException("Datos comprimidos demasiado grandes");
            }
        } catch (DataFormatException e) {
            throw new IOException("Datos comprimidos dañados");
        } finally {
            inflater.end();
        }
        return salida.toByteArray();
    }
}
