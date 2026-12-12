package org.proyecto.analisis;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lee la metadata de documentos de Office: Word (.docx), Excel (.xlsx) y PowerPoint (.pptx).
 *
 * Los tres son en realidad un archivo ZIP con varios XML dentro, y comparten las mismas partes:
 *   docProps/core.xml  -> autor, título, fechas, quién lo modificó por última vez
 *   docProps/app.xml   -> programa con el que se hizo, empresa, páginas, diapositivas
 * Solo cambia la carpeta del contenido (word/, xl/ o ppt/), que nos dice qué tipo es.
 *
 * Es una sola clase (y no una por tipo) porque los tres empiezan con la misma firma:
 * el programa elige el lector por la firma, así que no podría distinguirlos.
 */
public class AnalizadorOffice extends AnalizadorBase {

    private static final String GRUPO = "Office";
    private static final int MAX_XML = 1024 * 1024;   // 1 MB: estos XML pesan 1 o 2 KB; más sería un archivo trampa

    // Archivo interno que solo tiene cada tipo de documento -> nombre que mostramos
    private static final Map<String, String> TIPOS = Map.of(
            "word/document.xml", "Word (.docx)",
            "xl/workbook.xml", "Excel (.xlsx)",
            "ppt/presentation.xml", "PowerPoint (.pptx)");

    // Datos de app.xml que nos interesan. Son etiquetas simples: <Application>Microsoft Office Word</Application>
    private static final Pattern DATO_APP = Pattern.compile(
            "<(Application|AppVersion|Company|Template|TotalTime|Pages|Words|Characters|Paragraphs|Slides)>([^<]+)</\\1>");

    @Override
    public String formato() {
        return "OFFICE";
    }

    /** Todo ZIP (y por tanto todo documento de Office) empieza con "PK" 03 04 */
    @Override
    protected byte[] firma() {
        return new byte[]{0x50, 0x4B, 0x03, 0x04};
    }

    @Override
    protected void leerContenido(File archivo, List<Metadato> datos) throws IOException {
        try (ZipFile zip = new ZipFile(archivo)) {

            String tipo = TIPOS.entrySet().stream()
                    .filter(t -> zip.getEntry(t.getKey()) != null)
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .orElse(null);
            if (tipo == null) {
                datos.add(new Metadato("Aviso", formato(), "Es un ZIP, pero no es un documento de Office"));
                return;
            }
            datos.add(new Metadato(GRUPO, "Tipo de documento", tipo));
            datos.add(new Metadato(GRUPO, "Archivos internos", String.valueOf(zip.size())));

            // core.xml usa las mismas etiquetas que el XMP (dc:creator, dc:title...), así que reutilizamos su lector
            String core = leerTextoInterno(zip, "docProps/core.xml");
            if (core != null) LectorXmp.leer(core, datos, GRUPO);

            String app = leerTextoInterno(zip, "docProps/app.xml");
            if (app != null) {
                Matcher m = DATO_APP.matcher(app);
                while (m.find()) datos.add(new Metadato(GRUPO, m.group(1), m.group(2).trim()));
            }
        }
    }

    /** Devuelve el contenido de un archivo de dentro del ZIP, o null si no existe. */
    private static String leerTextoInterno(ZipFile zip, String ruta) throws IOException {
        ZipEntry entrada = zip.getEntry(ruta);
        if (entrada == null) return null;                     // no existe: no pasa nada

        try (InputStream in = zip.getInputStream(entrada)) {
            byte[] bytes = in.readNBytes(MAX_XML + 1);
            if (bytes.length > MAX_XML) {
                throw new IOException(ruta + " es demasiado grande (¿archivo trampa?)");
            }
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
