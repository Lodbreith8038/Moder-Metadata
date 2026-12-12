package org.proyecto.adaptacion;

/**
 * La boleta de cada análisis. La crea EstrategiaBase.ejecutar(); la usan Monitor.registrar()
 * y VentanaLote.analizarYGuardar().
 *
 * @param valor      lo que produjo la estrategia (null si falló)
 * @param estrategia quién lo hizo: "rapida", "segura" o "precisa"
 * @param duracionMs cuánto tardó, en milisegundos
 * @param error      el mensaje si falló; null si todo fue bien
 * @param <S>        salida: el ResultadoAnalisis
 */
public record Resultado<S>(S valor, String estrategia, long duracionMs, String error) {

    /** Dice si hubo error. Lo llama: esFallo, la pregunta que VentanaLote.crearMotor() le da al Monitor. */
    public boolean tieneError() {
        return error != null;
    }
}
