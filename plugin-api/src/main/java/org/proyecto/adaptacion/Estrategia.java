package org.proyecto.adaptacion;

/**
 * Contrato que cumplen las 3 estrategias: LecturaRapida, LecturaSegura y LecturaPrecisa (Scala).
 * MotorAdaptativo y SelectorEstrategia solo conocen este contrato, no las clases concretas.
 *
 * @param <E> entrada: el File que se analiza
 * @param <S> salida: el ResultadoAnalisis
 */
public interface Estrategia<E, S> {

    /** Da el nombre corto: "rapida", "segura" o "precisa". Lo llama: EstrategiaBase.ejecutar(). */
    String id();

    /** Dice si puede trabajar con estas medidas; por defecto, siempre sí. Lo llama: SelectorEstrategia.elegir(). */
    default boolean soporta(Contexto contexto) {
        return true;
    }

    /** Analiza la entrada y devuelve el Resultado, sin lanzar errores. Lo llama: MotorAdaptativo.procesar(). */
    Resultado<S> ejecutar(E entrada);
}
