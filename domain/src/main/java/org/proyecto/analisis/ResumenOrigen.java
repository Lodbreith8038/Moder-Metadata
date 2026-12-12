package org.proyecto.analisis;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Resumen para personas: con qué programa se creó el archivo, cuándo, y si se modificó después.
 *
 * Usa sobre todo datos guardados DENTRO del archivo. Las fechas del sistema (grupo "Archivo")
 * cambian cada vez que el archivo se copia o se descarga, así que solo se usan para la fecha
 * de creación cuando el archivo no guarda ninguna.
 *
 * @param creadoCon     programa o cámara que creó el archivo
 * @param fechaCreacion fecha guardada dentro del archivo
 * @param modificado    true si hay señales de que se editó después de crearse
 * @param modificadoCon programa con el que se editó (si modificado es true)
 */
public record ResumenOrigen(String creadoCon, String fechaCreacion, boolean modificado, String modificadoCon) {

    private static final String NO_CONSTA = "No consta en el archivo";

    public static ResumenOrigen de(List<Metadato> datos) {
        // "grupo/clave" en minúsculas -> valor; así "PDF/Creator" (programa) no se confunde con "Office/creator" (persona)
        Map<String, String> d = new HashMap<>();
        for (Metadato m : datos) {
            d.putIfAbsent((m.grupo() + "/" + m.clave()).toLowerCase(Locale.ROOT), m.valor());
        }

        String camara = unir(d.get("exif/marca de cámara"), d.get("exif/modelo de cámara"));
        String creadoCon = primero(
                programaDeIA(d),
                d.get("office/application"),
                programaDePdf(d.get("pdf/creator"), d.get("pdf/producer")),
                camara == null ? null : "Cámara " + camara,
                d.get("c2pa/generador"),
                d.get("xmp/creatortool"),
                d.get("exif/software"), d.get("texto png/software"));

        String fecha = primero(
                d.get("exif/fecha original"), d.get("xmp/createdate"), d.get("pdf/creationdate"),
                d.get("office/created"), d.get("texto png/creation time"),
                // Si el archivo no la guarda, la más antigua de las fechas del sistema: un archivo
                // no se puede modificar antes de crearse, así que es la más cercana a su origen
                masAntigua(d.get("archivo/fecha de creación"), d.get("archivo/fecha de modificación")));

        // ¿Modificado? Se compara la fecha de creación con la de la última modificación que guarda cada formato
        String editor = null;
        boolean modificado = true;
        if (distintas(d.get("office/created"), d.get("office/modified"))) {
            editor = d.get("office/application");
        } else if (distintas(d.get("pdf/creationdate"), d.get("pdf/moddate"))) {
            editor = d.get("pdf/producer");
        } else if (distintas(d.get("exif/fecha original"), d.get("exif/fecha de modificación"))) {
            editor = primero(d.get("exif/software"), d.get("xmp/creatortool"));
        } else if (distintas(d.get("xmp/createdate"), d.get("xmp/modifydate"))) {
            editor = d.get("xmp/creatortool");
        } else if (d.getOrDefault("c2pa/digitalsourcetype", "").startsWith("composite")) {
            editor = d.get("c2pa/generador");             // C2PA dice "foto real editada con IA"
        } else {
            modificado = false;
        }

        return new ResumenOrigen(
                creadoCon == null ? NO_CONSTA : legible(creadoCon),
                fecha == null ? NO_CONSTA : normalizar(fecha),
                modificado,
                modificado && editor == null ? "No consta con qué programa" : legible(editor));
    }

    /** Deja el nombre del programa como lo diría una persona. */
    private static String legible(String programa) {
        if (programa == null) return null;
        if (programa.startsWith("Mozilla/")) {                       // PDF impreso desde un navegador
            String navegador = programa.contains("Edg/") ? "Microsoft Edge"
                    : programa.contains("Firefox/") ? "Firefox"
                    : programa.contains("Chrome/") ? "Google Chrome" : "un navegador web";
            return navegador + " (página guardada como PDF)";
        }
        if (programa.contains("$")) {                                // LibreOffice/26.2.7.3$Linux... -> LibreOffice 26.2.7.3
            programa = programa.substring(0, programa.indexOf('$')).replace('/', ' ');
        }
        return programa.replaceAll("\\s*[\\[(]https?://[^\\])]*[\\])]", "").trim();   // quita direcciones web
    }

    /** Los generadores de imágenes con IA no escriben "Software": se reconocen por los datos que guardan. */
    private static String programaDeIA(Map<String, String> d) {
        if (d.containsKey("texto png/workflow") || d.getOrDefault("texto png/prompt", "").startsWith("{")) return "ComfyUI";
        if (d.getOrDefault("texto png/parameters", "").contains("Steps:")
                || d.getOrDefault("exif/comentario de usuario", "").contains("Steps:")) return "Stable Diffusion (AUTOMATIC1111 / Forge)";
        if (Stream.of("invokeai_metadata", "sd-metadata", "dream").anyMatch(k -> d.containsKey("texto png/" + k))) return "InvokeAI";
        if (d.getOrDefault("texto png/comment", "").contains("\"sampler\"")) return "NovelAI";
        return null;
    }

    /** PDF: "Creator" es el programa del documento y "Producer" el que hizo el PDF. Ej.: "Writer (LibreOffice 26.2)". */
    private static String programaDePdf(String creator, String producer) {
        if (creator == null) return producer;
        if (producer == null || producer.contains(creator)) return creator;
        return creator + " (" + producer + ")";
    }

    private static boolean distintas(String fecha1, String fecha2) {
        return fecha1 != null && fecha2 != null && !normalizar(fecha1).equals(normalizar(fecha2));
    }

    /** Todas las fechas al mismo formato: "2023:11:05 14:30:00" o "2023-11-05T14:30:00Z" -> "2023-11-05 14:30:00" */
    private static String normalizar(String s) {
        s = s.trim();
        if (s.length() < 10 || !s.substring(0, 4).chars().allMatch(Character::isDigit)) return s;
        String fecha = s.substring(0, 10).replace(':', '-');
        boolean conHora = s.length() >= 19 && (s.charAt(10) == ' ' || s.charAt(10) == 'T');
        return conHora ? fecha + " " + s.substring(11, 19) : fecha;
    }

    /** Las dos vienen como "2026-11-02 19:18:43": comparadas como texto, la menor es la más antigua. */
    private static String masAntigua(String fecha1, String fecha2) {
        if (fecha1 == null) return fecha2;
        if (fecha2 == null) return fecha1;
        return fecha1.compareTo(fecha2) <= 0 ? fecha1 : fecha2;
    }

    private static String primero(String... valores) {
        for (String v : valores) if (v != null && !v.isBlank()) return v.trim();
        return null;
    }

    private static String unir(String marca, String modelo) {
        if (marca == null) return modelo;
        if (modelo == null || modelo.startsWith(marca)) return modelo == null ? marca : modelo;  // "Canon" + "Canon EOS R6"
        return marca + " " + modelo;
    }
}
