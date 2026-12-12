package org.proyecto.adaptacion;

/**
 * Una regla del JSON: si la métrica pasa del umbral, se usa esa estrategia.
 * Las crea Gson al leer el JSON; las revisa SelectorEstrategia.elegir().
 *
 * @param metrica    qué dato de la ficha mirar: "latencia" o "error"
 * @param umbral     el límite: en el JSON, 100 (ms) para latencia y 0.05 para error
 * @param estrategia la clase que se usa si se pasa del límite
 * @param motivo     el texto que sale en "Por qué ese método"
 */
public record Regla(String metrica, double umbral, String estrategia, String motivo) {

    public static final String LATENCIA = "latencia";
    public static final String ERROR = "error";

    /** Revisa que la regla esté bien escrita; si no, el programa avisa al abrir. Lo llama: Gson, al leer el JSON. */
    public Regla {
        if (!LATENCIA.equals(metrica) && !ERROR.equals(metrica)) {
            throw new IllegalArgumentException("Métrica desconocida en una regla: " + metrica
                    + " (se espera \"" + LATENCIA + "\" o \"" + ERROR + "\")");
        }
        if (estrategia == null || estrategia.isBlank()) {
            throw new IllegalArgumentException("Falta la estrategia en la regla de " + metrica);
        }
    }

    /** Dice si la ficha pasa el umbral de esta regla. Lo llama: SelectorEstrategia.elegir(). */
    public boolean seCumple(Contexto contexto) {
        double valor = LATENCIA.equals(metrica) ? contexto.latenciaMediaMs() : contexto.tasaError();
        return valor > umbral;
    }
}
