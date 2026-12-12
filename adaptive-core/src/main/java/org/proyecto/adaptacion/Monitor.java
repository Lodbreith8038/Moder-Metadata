package org.proyecto.adaptacion;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Predicate;

/**
 * Mide: guarda los últimos resultados (la ventana) y calcula la latencia media y la tasa de error.
 * No decide nada; eso lo hace SelectorEstrategia. Lo crea y lo usa MotorAdaptativo.
 * Sus métodos son synchronized porque el análisis corre en otro hilo.
 *
 * @param <S> salida: el ResultadoAnalisis
 */
public class Monitor<S> {

    private final int ventana;   // cuántos resultados guarda (5, del JSON)
    private final Predicate<Resultado<S>> esFallo;   // pregunta de sí o no: ¿este resultado es un fallo?
    private final Deque<Resultado<S>> ultimos = new ArrayDeque<>();   // la fila con los últimos resultados

    /** Guarda el tamaño de la ventana y cómo reconocer un fallo. Lo llama: el constructor de MotorAdaptativo. */
    public Monitor(int ventana, Predicate<Resultado<S>> esFallo) {
        if (ventana < 1) throw new IllegalArgumentException("La ventana debe ser de al menos 1");
        this.ventana = ventana;
        this.esFallo = esFallo;
    }

    /** Mete el resultado al final de la fila y, si se pasa de la ventana, saca el más viejo. Lo llama: MotorAdaptativo.procesar(), después de cada archivo. */
    public synchronized void registrar(Resultado<S> resultado) {
        ultimos.addLast(resultado);
        if (ultimos.size() > ventana) ultimos.removeFirst();
    }

    /** Calcula la ficha Contexto (latencia media, tasa de error y muestras) con la fila. Lo llama: MotorAdaptativo.procesar(), antes de cada archivo. */
    public synchronized Contexto contexto() {
        if (ultimos.isEmpty()) return Contexto.inicial();

        double latencia = ultimos.stream()
                .mapToLong(Resultado::duracionMs)
                .average()
                .orElse(0);
        long fallos = ultimos.stream()
                .filter(esFallo)
                .count();
        return new Contexto(latencia, (double) fallos / ultimos.size(), ultimos.size());
    }

    /** Vacía la fila. Lo llama: MotorAdaptativo.reiniciar(), con el botón "Limpiar lista". */
    public synchronized void reiniciar() {
        ultimos.clear();
    }
}
