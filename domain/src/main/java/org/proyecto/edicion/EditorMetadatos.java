package org.proyecto.edicion;

import org.proyecto.analisis.Metadato;
import org.proyecto.analisis.RegistroAnalizadores;
import org.proyecto.analisis.ResultadoAnalisis;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Crea una copia del archivo con los rastros de IA cambiados por caracteres aleatorios.
 * El original nunca se toca.
 *
 * Truco: cada texto se cambia por otro DEL MISMO LARGO. Así nada se mueve de sitio dentro
 * del archivo y no hace falta reconstruir su formato. Solo PNG necesita un paso más
 * (recalcular la suma de control CRC de cada bloque) y Office se reescribe porque sus
 * datos van comprimidos dentro de un ZIP.
 *
 * Si algo no se puede cambiar con seguridad, no se intenta: se lanza una IOException
 * explicando por qué, y no queda ninguna copia a medias.
 */
public final class EditorMetadatos {

    private static final long MAXIMO_BYTES = 150L * 1024 * 1024;   // se carga entero en memoria
    private static final String LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom AZAR = new SecureRandom();
    // Codificaciones en las que puede estar guardado un texto dentro del archivo
    private static final List<Charset> CODIFICACIONES = List.of(
            StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, StandardCharsets.UTF_16BE, StandardCharsets.UTF_16LE);

    /** Una zona del archivo donde se permite cambiar bytes: [inicio, fin). */
    private record Zona(int inicio, int fin) {
    }

    private EditorMetadatos() {
    }

    /**
     * @return la copia creada (por ejemplo foto_sin_ia.png, junto al original)
     * @throws IOException con un mensaje para la persona si no se puede hacer sin riesgo
     */
    public static File quitarRastrosDeIA(ResultadoAnalisis r) throws IOException {
        if (r.tieneError()) throw new IOException("No se puede modificar: el archivo está dañado (" + r.error() + ")");
        List<Metadato> sospechosos = r.veredicto().sospechosos();
        if (sospechosos.isEmpty()) throw new IOException("Este archivo no tiene rastros de IA en sus metadatos");

        File original = r.archivo();
        File copia = nombreLibre(original);
        try {
            if (r.formato().equals("OFFICE")) {
                reescribirOffice(original, copia, sospechosos);
            } else {
                sobrescribirBytes(original, copia, r.formato(), sospechosos);
            }
            verificar(original, copia, r.formato());
            return copia;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(copia.toPath());      // nunca dejamos una copia a medias
            throw e instanceof IOException io ? io : new IOException("No se pudo modificar: " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------ JPG, PNG y PDF

    private static void sobrescribirBytes(File original, File copia, String formato, List<Metadato> sospechosos)
            throws IOException {
        if (original.length() > MAXIMO_BYTES) throw new IOException("No se puede modificar: el archivo es demasiado grande");
        byte[] b = Files.readAllBytes(original.toPath());
        List<Zona> zonas = zonasDeMetadatos(b, formato);

        for (Metadato m : sospechosos) {
            if (!reemplazar(b, m.valor(), zonas, "")) {
                throw new IOException("No se puede modificar: el dato \"" + m.clave()
                        + "\" está comprimido o codificado dentro del archivo");
            }
            // En PNG el nombre del bloque también delata (por ejemplo "workflow" de ComfyUI): se cambia igual
            if (m.grupo().equals("Texto PNG")) reemplazar(b, m.clave(), zonas, "\0");
        }
        if (formato.equals("PNG")) recalcularCrc(b);
        Files.write(copia.toPath(), b, StandardOpenOption.CREATE_NEW);
    }

    /**
     * Dónde se permite cambiar bytes. Así nunca se toca la imagen en sí, aunque por casualidad
     * contenga los mismos bytes que un texto: JPG solo antes de los píxeles, PNG solo fuera de IDAT.
     */
    private static List<Zona> zonasDeMetadatos(byte[] b, String formato) {
        List<Zona> zonas = new ArrayList<>();
        if (formato.equals("JPG")) {
            int i = 2;                                   // después de FF D8
            while (i + 4 <= b.length && (b[i] & 0xFF) == 0xFF && (b[i + 1] & 0xFF) != 0xDA) {
                i += 2 + (((b[i + 2] & 0xFF) << 8) | (b[i + 3] & 0xFF));
            }
            zonas.add(new Zona(0, Math.min(i, b.length)));
        } else if (formato.equals("PNG")) {
            for (int pos = 8; pos + 12 <= b.length; ) {
                int largo = leerEntero(b, pos);
                if (largo < 0 || pos + 12L + largo > b.length) break;
                String tipo = new String(b, pos + 4, 4, StandardCharsets.US_ASCII);
                if (!tipo.equals("IDAT")) zonas.add(new Zona(pos + 8, pos + 8 + largo));
                pos += 12 + largo;
            }
        } else {
            zonas.add(new Zona(0, b.length));
        }
        return zonas;
    }

    /** Cambia todas las apariciones del texto (en cualquier codificación) por caracteres aleatorios. */
    private static boolean reemplazar(byte[] b, String texto, List<Zona> zonas, String terminador) {
        if (texto == null || texto.isBlank()) return true;
        boolean encontrado = false;
        for (Charset cs : CODIFICACIONES) {
            byte[] buscado = (texto + terminador).getBytes(cs);
            int largoTexto = texto.getBytes(cs).length;
            int bytesPorLetra = cs.name().startsWith("UTF-16") ? 2 : 1;
            for (Zona z : zonas) {
                for (int i = indice(b, buscado, z.inicio(), z.fin()); i >= 0; i = indice(b, buscado, i + 1, z.fin())) {
                    byte[] nuevo = aleatorio(largoTexto / bytesPorLetra).getBytes(cs);
                    System.arraycopy(nuevo, 0, b, i, nuevo.length);
                    encontrado = true;
                }
            }
        }
        return encontrado;
    }

    /** PNG guarda una suma de control (CRC) por bloque: si cambian sus bytes, hay que recalcularla. */
    private static void recalcularCrc(byte[] b) {
        for (int pos = 8; pos + 12 <= b.length; ) {
            int largo = leerEntero(b, pos);
            if (largo < 0 || pos + 12L + largo > b.length) break;
            CRC32 crc = new CRC32();
            crc.update(b, pos + 4, 4 + largo);           // tipo + datos
            int valor = (int) crc.getValue();
            int donde = pos + 8 + largo;
            b[donde] = (byte) (valor >>> 24);
            b[donde + 1] = (byte) (valor >>> 16);
            b[donde + 2] = (byte) (valor >>> 8);
            b[donde + 3] = (byte) valor;
            pos += 12 + largo;
        }
    }

    // ------------------------------------------------------------------ Office

    /** Copia el ZIP entero cambiando el texto solo dentro de docProps/ (core.xml, app.xml...). */
    private static void reescribirOffice(File original, File copia, List<Metadato> sospechosos) throws IOException {
        Set<Metadato> pendientes = new HashSet<>(sospechosos);
        try (ZipFile zip = new ZipFile(original);
             ZipOutputStream salida = new ZipOutputStream(new FileOutputStream(copia))) {
            for (ZipEntry entrada : Collections.list(zip.entries())) {
                byte[] contenido;
                try (InputStream in = zip.getInputStream(entrada)) {
                    contenido = in.readAllBytes();
                }
                if (entrada.getName().startsWith("docProps/") && entrada.getName().endsWith(".xml")) {
                    String xml = new String(contenido, StandardCharsets.UTF_8);
                    for (Metadato m : sospechosos) {
                        if (xml.contains(m.valor())) {
                            xml = xml.replace(m.valor(), aleatorio(m.valor().length()));
                            pendientes.remove(m);
                        }
                    }
                    contenido = xml.getBytes(StandardCharsets.UTF_8);
                }
                salida.putNextEntry(new ZipEntry(entrada.getName()));
                salida.write(contenido);
                salida.closeEntry();
            }
        }
        if (!pendientes.isEmpty()) {
            throw new IOException("No se puede modificar: no se encontró el dato \""
                    + pendientes.iterator().next().clave() + "\" dentro del documento");
        }
    }

    // ------------------------------------------------------------------ comprobación final

    /**
     * La copia solo se da por buena si: se analiza sin errores, sigue siendo del mismo formato,
     * el detector ya no encuentra IA y, en imágenes, los píxeles son idénticos al original.
     */
    private static void verificar(File original, File copia, String formato) throws IOException {
        ResultadoAnalisis nuevo = new RegistroAnalizadores().analizar(copia);
        if (nuevo.tieneError() || !nuevo.formato().equals(formato)) {
            throw new IOException("No se pudo modificar sin dañarlo: la copia no se puede leer bien");
        }
        if (nuevo.veredicto().hayEvidencia()) {
            throw new IOException("No se pudo quitar todo: " + String.join("; ", nuevo.veredicto().pistas()));
        }
        if (formato.equals("PNG") || formato.equals("JPG")) {
            BufferedImage antes = ImageIO.read(original);
            if (antes != null && !mismosPixeles(antes, ImageIO.read(copia))) {
                throw new IOException("No se pudo modificar sin dañarlo: la imagen cambió");
            }
        }
    }

    private static boolean mismosPixeles(BufferedImage a, BufferedImage b) {
        if (b == null || a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return false;
        int[] filaA = new int[a.getWidth()], filaB = new int[a.getWidth()];
        for (int y = 0; y < a.getHeight(); y++) {
            a.getRGB(0, y, a.getWidth(), 1, filaA, 0, a.getWidth());
            b.getRGB(0, y, b.getWidth(), 1, filaB, 0, b.getWidth());
            if (!java.util.Arrays.equals(filaA, filaB)) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ ayudas

    /** foto.png -> foto_sin_ia.png (o foto_sin_ia_2.png si ya existe). */
    private static File nombreLibre(File original) {
        String nombre = original.getName();
        int punto = nombre.lastIndexOf('.');
        String base = punto > 0 ? nombre.substring(0, punto) : nombre;
        String extension = punto > 0 ? nombre.substring(punto) : "";
        File copia = new File(original.getParentFile(), base + "_sin_ia" + extension);
        for (int n = 2; copia.exists(); n++) {
            copia = new File(original.getParentFile(), base + "_sin_ia_" + n + extension);
        }
        return copia;
    }

    private static String aleatorio(int largo) {
        StringBuilder sb = new StringBuilder(largo);
        for (int i = 0; i < largo; i++) sb.append(LETRAS.charAt(AZAR.nextInt(LETRAS.length())));
        return sb.toString();
    }

    private static int indice(byte[] b, byte[] buscado, int desde, int hasta) {
        for (int i = desde; i + buscado.length <= hasta; i++) {
            int j = 0;
            while (j < buscado.length && b[i + j] == buscado[j]) j++;
            if (j == buscado.length) return i;
        }
        return -1;
    }

    private static int leerEntero(byte[] b, int pos) {
        return ((b[pos] & 0xFF) << 24) | ((b[pos + 1] & 0xFF) << 16) | ((b[pos + 2] & 0xFF) << 8) | (b[pos + 3] & 0xFF);
    }
}
