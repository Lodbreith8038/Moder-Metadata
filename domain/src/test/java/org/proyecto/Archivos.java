package org.proyecto;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

/** Acceso a los archivos de ejemplo de src/test/resources/archivos. Los comparte domain con los demás módulos. */
public final class Archivos {

    private static Path copias;   // carpeta temporal para los archivos que llegan dentro de un jar

    private Archivos() {
    }

    /** Devuelve el archivo de ejemplo. Lo llaman: las pruebas de todos los módulos. */
    public static File de(String nombre) {
        URL url = Archivos.class.getResource("/archivos/" + nombre);
        if (url == null) throw new IllegalArgumentException("No existe el archivo de prueba " + nombre);
        try {
            if (url.getProtocol().equals("file")) return new File(url.toURI());

            // Desde otro módulo, Maven entrega los archivos dentro del jar de pruebas de domain:
            // se copian a una carpeta temporal para poder leerlos como archivos normales
            if (copias == null) {
                copias = Files.createTempDirectory("archivos-de-prueba");
                copias.toFile().deleteOnExit();
            }
            Path copia = copias.resolve(nombre);
            if (Files.notExists(copia)) {
                try (InputStream entrada = url.openStream()) {
                    Files.copy(entrada, copia);
                }
                copia.toFile().deleteOnExit();
            }
            return copia.toFile();
        } catch (URISyntaxException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Copia un archivo de ejemplo a una carpeta temporal (para pruebas que crean archivos al lado). */
    public static File copiarA(Path carpeta, String nombre) {
        try {
            return Files.copy(de(nombre).toPath(), carpeta.resolve(nombre)).toFile();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
