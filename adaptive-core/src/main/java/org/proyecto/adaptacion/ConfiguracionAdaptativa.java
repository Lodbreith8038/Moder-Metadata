package org.proyecto.adaptacion;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Los datos de config/adaptacion.json convertidos en objeto: ventana, minimoMuestras, porDefecto y reglas.
 * La crea cargar(); la usan MotorAdaptativo y SelectorEstrategia.
 */
public record ConfiguracionAdaptativa(int ventana, int minimoMuestras, String porDefecto, List<Regla> reglas) {

    /** Dónde está el JSON: la carpeta config de la raíz del proyecto. */
    public static final Path RUTA = buscarHaciaArriba(Path.of("config", "adaptacion.json"));

    /** Revisa los datos cuando Gson crea el objeto. Lo llama: Gson, dentro de cargar(). */
    public ConfiguracionAdaptativa {
        if (porDefecto == null || porDefecto.isBlank()) {
            throw new IllegalArgumentException("Falta \"porDefecto\" en la configuración");
        }
        reglas = reglas == null ? List.of() : List.copyOf(reglas);   // sin reglas: lista vacía; con reglas: copia que no se puede modificar
    }

    /** Da los nombres de clase del JSON (la por defecto y las de las reglas), sin repetir. Lo llama: el constructor de SelectorEstrategia. */
    public List<String> clasesUsadas() {
        return Stream.concat(Stream.of(porDefecto), reglas.stream().map(Regla::estrategia))
                .distinct()
                .toList();
    }

    /** Carga el JSON de la carpeta config. Lo llama: VentanaLote.crearMotor(), al abrir la ventana. */
    public static ConfiguracionAdaptativa cargar() throws IOException {
        return cargar(RUTA);
    }

    /** Abre el JSON, lo convierte en objeto con Gson y lo cierra (el try lo cierra solo). Lo llaman: cargar() y las pruebas. */
    public static ConfiguracionAdaptativa cargar(Path ruta) throws IOException {
        try (Reader lector = Files.newBufferedReader(ruta, StandardCharsets.UTF_8)) {
            ConfiguracionAdaptativa config = new Gson().fromJson(lector, ConfiguracionAdaptativa.class);
            if (config == null) throw new IOException(ruta + " está vacío");
            return config;
        } catch (JsonParseException e) {
            throw new IOException(ruta + " no es un JSON válido: " + e.getMessage(), e);
        }
    }

    /**
     * Busca la ruta en la carpeta actual y, si no está, en las de arriba que sigan siendo del proyecto
     * (las que tienen pom.xml). Así se encuentra igual desde la raíz o desde un módulo. Lo usa: RUTA.
     */
    static Path buscarHaciaArriba(Path ruta) {
        for (Path carpeta = Path.of("").toAbsolutePath(); carpeta != null; carpeta = carpeta.getParent()) {
            if (Files.exists(carpeta.resolve(ruta))) return carpeta.resolve(ruta);
            Path arriba = carpeta.getParent();
            if (arriba == null || !Files.exists(arriba.resolve("pom.xml"))) break;   // arriba ya no es del proyecto
        }
        return ruta;
    }
}
