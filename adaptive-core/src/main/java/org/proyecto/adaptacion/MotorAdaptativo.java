package org.proyecto.adaptacion;

import java.util.function.Predicate;

/**
 * Conecta todo. Por cada archivo: pide la ficha al Monitor, el Selector elige la estrategia,
 * la estrategia analiza y el resultado vuelve al Monitor. Lo crea VentanaLote.crearMotor().
 *
 * @param <E> entrada: el File que se analiza
 * @param <S> salida: el ResultadoAnalisis
 */
public class MotorAdaptativo<E, S> {

    /**
     * Lo que pasó con un archivo. Lo crea procesar(); lo lee VentanaLote.analizarYGuardar().
     *
     * @param resultado lo que devolvió la estrategia (valor, cuál fue y cuánto tardó)
     * @param motivo    por qué se eligió esa estrategia
     * @param contexto  las medidas que había al decidir
     */
    public record Paso<S>(Resultado<S> resultado, String motivo, Contexto contexto) {
    }

    private final Monitor<S> monitor;
    private final SelectorEstrategia<E, S> selector;

    /** Crea el Monitor y el Selector con los datos del JSON. Lo llama: VentanaLote.crearMotor(). */
    public MotorAdaptativo(ConfiguracionAdaptativa config, Predicate<Resultado<S>> esFallo) {
        this.monitor = new Monitor<>(config.ventana(), esFallo);
        this.selector = new SelectorEstrategia<>(config);
    }

    /** Analiza un archivo en 4 pasos: medir, elegir, ejecutar y registrar. Lo llama: VentanaLote.analizarYGuardar(), una vez por archivo. */
    public Paso<S> procesar(E entrada) {
        Contexto contexto = monitor.contexto();
        SelectorEstrategia.Decision<E, S> decision = selector.elegir(contexto);
        Resultado<S> resultado = decision.estrategia().ejecutar(entrada);
        monitor.registrar(resultado);
        return new Paso<>(resultado, decision.motivo(), contexto);
    }

    /** Reinicia las medidas del Monitor. Lo llama: VentanaLote.limpiar(), con el botón "Limpiar lista". */
    public void reiniciar() {
        monitor.reiniciar();
    }
}
