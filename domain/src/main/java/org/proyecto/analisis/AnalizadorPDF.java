package org.proyecto.analisis;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lee la metadata de un PDF sin librerías externas.
 *
 * Un PDF es texto mezclado con bloques binarios. Los metadatos están en dos sitios:
 *   1. El diccionario "Info":   5 0 obj << /Author (Ana) /Producer (Microsoft Word) >> endobj
 *      Al final del archivo se dice qué objeto es:   /Info 5 0 R
 *   2. Un bloque XMP (el mismo XML que en JPG y PNG):   <x:xmpmeta ...> ... </x:xmpmeta>
 *
 * Los PDF modernos suelen guardar muchos objetos comprimidos juntos en un "ObjStm".
 * Los descomprimimos y los añadimos al final del texto como si fueran objetos normales,
 * así el resto de la búsqueda funciona igual.
 */
public class AnalizadorPDF extends AnalizadorBase {

    private static final String GRUPO = "PDF";
    private static final long MAX_COMPLETO = 32L * 1024 * 1024;   // hasta 32 MB se lee entero
    private static final int TROZO = 8 * 1024 * 1024;             // si es más grande: 8 MB del inicio y 8 del final
    private static final int MAX_DESCOMPRIMIDO = 20 * 1024 * 1024; // por cada bloque comprimido

    // Datos del diccionario Info que mostramos
    private static final String[] CLAVES_INFO =
            {"Title", "Author", "Subject", "Keywords", "Creator", "Producer", "CreationDate", "ModDate"};

    private static final Pattern VERSION = Pattern.compile("^%PDF-(\\d\\.\\d)");
    private static final Pattern TOTAL_PAGINAS = Pattern.compile("/Count\\s+(\\d+)");
    // Un objeto con su diccionario justo antes de los datos:  12 0 obj << ... >> stream
    private static final Pattern OBJETO_CON_DATOS =
            Pattern.compile("(\\d+)\\s+\\d+\\s+obj\\s*<<(.*?)>>\\s*stream\\r?\\n", Pattern.DOTALL);

    @Override
    public String formato() {
        return "PDF";
    }

    /** Todo PDF empieza con el texto "%PDF-" */
    @Override
    protected byte[] firma() {
        return "%PDF-".getBytes(StandardCharsets.US_ASCII);
    }

    @Override
    protected void leerContenido(File archivo, List<Metadato> datos) throws IOException {
        boolean completo = archivo.length() <= MAX_COMPLETO;
        // ISO-8859-1 convierte cada byte en un carácter, sin perder ninguno: así podemos buscar con texto
        String pdf = new String(leerBytes(archivo, completo), StandardCharsets.ISO_8859_1);
        pdf = agregarObjetosComprimidos(pdf);

        Matcher version = VERSION.matcher(pdf);
        if (version.find()) datos.add(new Metadato(GRUPO, "Versión", version.group(1)));

        // El total de páginas está en el índice de páginas:  /Root -> catálogo -> /Pages -> /Count
        String catalogo = buscarObjetoReferido(pdf, pdf, "Root");
        String paginas = catalogo == null ? null : buscarObjetoReferido(pdf, catalogo, "Pages");
        Matcher total = paginas == null ? null : TOTAL_PAGINAS.matcher(paginas);
        if (total != null && total.find()) datos.add(new Metadato(GRUPO, "Páginas", total.group(1)));

        String info = buscarObjetoReferido(pdf, pdf, "Info");
        if (info != null) {
            for (String clave : CLAVES_INFO) {
                String valor = leerValor(info, clave);
                if (valor == null || valor.isBlank()) continue;
                datos.add(new Metadato(GRUPO, clave, clave.endsWith("Date") ? formatearFecha(valor) : valor.trim()));
            }
        } else if (pdf.contains("/Info")) {
            datos.add(new Metadato("Aviso", GRUPO, "El PDF dice tener datos de autor y programa, pero no se pudieron leer"));
        }

        int inicioXmp = pdf.indexOf("<x:xmpmeta");
        int finXmp = inicioXmp < 0 ? -1 : pdf.indexOf("</x:xmpmeta>", inicioXmp);
        if (finXmp > 0) {
            // El XMP está en UTF-8: lo volvemos a bytes y lo leemos bien para no romper las tildes
            byte[] xmp = pdf.substring(inicioXmp, finXmp).getBytes(StandardCharsets.ISO_8859_1);
            LectorXmp.leer(new String(xmp, StandardCharsets.UTF_8), datos);
        }
    }

    /** Lee el archivo entero, o el principio y el final si es muy grande (ahí suelen estar los metadatos). */
    private static byte[] leerBytes(File archivo, boolean completo) throws IOException {
        if (completo) return Files.readAllBytes(archivo.toPath());

        byte[] bytes = new byte[2 * TROZO];
        try (RandomAccessFile raf = new RandomAccessFile(archivo, "r")) {
            raf.readFully(bytes, 0, TROZO);
            raf.seek(archivo.length() - TROZO);
            raf.readFully(bytes, TROZO, TROZO);
        }
        return bytes;
    }

    /**
     * Los ObjStm guardan varios objetos comprimidos juntos. Cada uno se descomprime y sus objetos
     * se añaden al final del texto con la forma normal "N 0 obj ... endobj".
     * Si un bloque no se puede descomprimir, se salta: el resto del PDF se sigue leyendo.
     */
    private static String agregarObjetosComprimidos(String pdf) {
        StringBuilder extra = new StringBuilder();
        Matcher m = OBJETO_CON_DATOS.matcher(pdf);
        while (m.find()) {
            String dic = m.group(2);
            if (!dic.contains("/ObjStm") || !dic.contains("/FlateDecode")) continue;
            int fin = pdf.indexOf("endstream", m.end());
            Matcher n = Pattern.compile("/N\\s+(\\d+)").matcher(dic);
            Matcher primero = Pattern.compile("/First\\s+(\\d+)").matcher(dic);
            if (fin < 0 || !n.find() || !primero.find()) continue;
            try {
                byte[] comprimido = pdf.substring(m.end(), fin).getBytes(StandardCharsets.ISO_8859_1);
                String datos = new String(descomprimir(comprimido, MAX_DESCOMPRIMIDO), StandardCharsets.ISO_8859_1);
                int desde = Integer.parseInt(primero.group(1));
                // Cabecera: "número posición número posición ..." y luego los objetos uno detrás de otro
                String[] cabecera = datos.substring(0, Math.min(desde, datos.length())).trim().split("\\s+");
                int cantidad = Math.min(Integer.parseInt(n.group(1)), cabecera.length / 2);
                for (int i = 0; i < cantidad; i++) {
                    int inicio = desde + Integer.parseInt(cabecera[2 * i + 1]);
                    int finObj = i + 1 < cantidad ? desde + Integer.parseInt(cabecera[2 * i + 3]) : datos.length();
                    extra.append('\n').append(cabecera[2 * i]).append(" 0 obj ")
                         .append(datos, inicio, Math.min(finObj, datos.length())).append(" endobj");
                }
            } catch (IOException | RuntimeException e) {
                // bloque dañado o con un formato que no conocemos: lo saltamos
            }
        }
        return extra.isEmpty() ? pdf : pdf + extra;
    }

    /**
     * Busca en "donde" una referencia "/Clave N G R" y devuelve el texto del objeto "N G obj ... endobj"
     * del PDF, o null si no aparece. Ejemplo: /Info 5 0 R -> el diccionario con autor, programa, fechas.
     */
    private static String buscarObjetoReferido(String pdf, String donde, String clave) {
        Matcher ref = Pattern.compile("/" + clave + "\\s+(\\d+)\\s+(\\d+)\\s+R").matcher(donde);
        String numero = null, generacion = null;
        while (ref.find()) {               // nos quedamos con el último: si el PDF se editó, es el más nuevo
            numero = ref.group(1);
            generacion = ref.group(2);
        }
        if (numero == null) return null;

        Matcher obj = Pattern.compile("(?<!\\d)" + numero + "\\s+" + generacion + "\\s+obj").matcher(pdf);
        int inicio = -1;
        while (obj.find()) inicio = obj.end();
        if (inicio < 0) return null;

        int fin = pdf.indexOf("endobj", inicio);
        return fin < 0 ? null : pdf.substring(inicio, fin);
    }

    /** Devuelve el texto de una clave del diccionario, por ejemplo /Author (Ana) -> "Ana". */
    private static String leerValor(String diccionario, String clave) {
        Matcher m = Pattern.compile("/" + clave + "(?![A-Za-z])\\s*([(<])").matcher(diccionario);
        if (!m.find()) return null;
        return m.group(1).equals("(")
                ? decodificar(leerTextoEntreParentesis(diccionario, m.end()))
                : decodificar(leerTextoHexadecimal(diccionario, m.end()));
    }

    /** Texto escrito como (Hola \(mundo\)): respeta paréntesis anidados y los escapes con \. */
    private static String leerTextoEntreParentesis(String s, int desde) {
        StringBuilder texto = new StringBuilder();
        int profundidad = 1;
        for (int i = desde; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char sig = s.charAt(++i);
                switch (sig) {
                    case 'n' -> texto.append('\n');
                    case 'r' -> texto.append('\r');
                    case 't' -> texto.append('\t');
                    case 'b' -> texto.append('\b');
                    case 'f' -> texto.append('\f');
                    case '\r', '\n' -> { }                       // salto de línea partido: se ignora
                    default -> {
                        if (sig >= '0' && sig <= '7') {          // \101 = carácter en octal
                            int fin = i;
                            while (fin < i + 3 && fin < s.length() && s.charAt(fin) >= '0' && s.charAt(fin) <= '7') fin++;
                            texto.append((char) Integer.parseInt(s.substring(i, fin), 8));
                            i = fin - 1;
                        } else {
                            texto.append(sig);                   // \( \) \\ -> el carácter tal cual
                        }
                    }
                }
            } else if (c == '(') {
                profundidad++;
                texto.append(c);
            } else if (c == ')') {
                if (--profundidad == 0) break;
                texto.append(c);
            } else {
                texto.append(c);
            }
        }
        return texto.toString();
    }

    /** Texto escrito en hexadecimal: <48 6F 6C 61> -> "Hola". */
    private static String leerTextoHexadecimal(String s, int desde) {
        int fin = s.indexOf('>', desde);
        String hex = s.substring(desde, fin < 0 ? s.length() : fin).replaceAll("\\s", "");
        if (hex.length() % 2 == 1) hex += "0";
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < hex.length(); i += 2) {
            texto.append((char) Integer.parseInt(hex.substring(i, i + 2), 16));
        }
        return texto.toString();
    }

    /** Los textos con tildes suelen venir en UTF-16 (empiezan con FE FF); los demás, en una codificación parecida a Latin-1. */
    private static String decodificar(String crudo) {
        byte[] b = crudo.getBytes(StandardCharsets.ISO_8859_1);
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) {
            return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) {
            return new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        }
        return crudo;
    }

    /** D:20231105143000+01'00'  ->  2023-11-05 14:30:00 */
    private static String formatearFecha(String valor) {
        String s = valor.startsWith("D:") ? valor.substring(2) : valor;
        if (s.length() < 8 || !s.substring(0, 8).chars().allMatch(Character::isDigit)) return valor;
        String fecha = s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6, 8);
        if (s.length() >= 14 && s.substring(8, 14).chars().allMatch(Character::isDigit)) {
            fecha += " " + s.substring(8, 10) + ":" + s.substring(10, 12) + ":" + s.substring(12, 14);
        }
        return fecha;
    }
}
