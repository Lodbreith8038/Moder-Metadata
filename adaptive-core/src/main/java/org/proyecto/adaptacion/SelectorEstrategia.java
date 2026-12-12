package org.proyecto.adaptacion;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Elige la estrategia de cada archivo usando la ficha Contexto que le pasa MotorAdaptativo
 * y las reglas del JSON. Le devuelve al Motor la estrategia elegida y el motivo.
 *
 * @param <E> entrada: el File que se analiza
 * @param <S> salida: el ResultadoAnalisis
 */
public class SelectorEstrategia<E, S> {

    /** La respuesta del Selector: qué estrategia usar y por qué. La lee MotorAdaptativo.procesar(). */
    public record Decision<E, S>(Estrategia<E, S> estrategia, String motivo) {
    }

    private final ConfiguracionAdaptativa config;
    private final Map<String, Estrategia<E, S>> estrategias = new LinkedHashMap<>();   // agenda: nombre de clase -> estrategia ya creada

    /** Crea las estrategias del JSON con Reflection y las guarda en la agenda. Lo llama: el constructor de MotorAdaptativo. */
    public SelectorEstrategia(ConfiguracionAdaptativa config) {
        this.config = config;
        for (String nombre : config.clasesUsadas()) {
            estrategias.put(nombre, CargadorEstrategias.crear(nombre));
        }
    }

    /** Elige: con pocas medidas (minimoMuestras), la por defecto; si no, la primera regla que se cumpla. Lo llama: MotorAdaptativo.procesar(). */
    public Decision<E, S> elegir(Contexto contexto) {
        Estrategia<E, S> porDefecto = estrategias.get(config.porDefecto());

        if (contexto.muestras() < config.minimoMuestras()) {
            return new Decision<>(porDefecto, "Primeros archivos: hasta tener " + config.minimoMuestras()
                    + " analizados no se compara nada y se usa la estrategia por defecto (van " + contexto.muestras() + ")");
        }

        for (Regla regla : config.reglas()) {
            Estrategia<E, S> candidata = estrategias.get(regla.estrategia());
            if (regla.seCumple(contexto) && candidata.soporta(contexto)) {
                return new Decision<>(candidata, regla.motivo() + ". " + medidas(contexto));
            }
        }
        return new Decision<>(porDefecto, "Todo en orden. " + medidas(contexto));
    }

    /** Escribe el texto con las medidas: "Últimos 5 archivos: ...". Lo llama: elegir(). */
    private static String medidas(Contexto c) {
        return String.format(Locale.ROOT, "Últimos %d archivos: %.0f ms de media cada uno, %.0f %% con errores",
                c.muestras(), c.latenciaMediaMs(), c.porcentajeError());
    }
}
