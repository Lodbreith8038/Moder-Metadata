package org.proyecto.adaptacion;

/**
 * Padre de las 3 estrategias: cronometra cada análisis y atrapa los errores para que un archivo
 * malo no detenga a los demás. Cada hija solo escribe procesar().
 *
 * @param <E> entrada: el File que se analiza
 * @param <S> salida: el ResultadoAnalisis
 */
public abstract class EstrategiaBase<E, S> implements Estrategia<E, S> {

    /** Lo que cada estrategia hace con el archivo; lo escribe cada hija. Lo llama: ejecutar(). */
    protected abstract S procesar(E entrada) throws Exception;

    /** Cronometra, llama a procesar() y arma el Resultado, aunque falle. Lo llama: MotorAdaptativo.procesar(). */
    @Override
    public final Resultado<S> ejecutar(E entrada) {
        long inicio = System.nanoTime();
        try {
            S valor = procesar(entrada);
            return new Resultado<>(valor, id(), milisegundosDesde(inicio), null);
        } catch (Exception e) {
            String motivo = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new Resultado<>(null, id(), milisegundosDesde(inicio), motivo);
        }
    }

    /** Calcula cuántos milisegundos pasaron desde inicio (el cronómetro va en nanosegundos). Lo llama: ejecutar(). */
    private static long milisegundosDesde(long inicioNanos) {
        return (System.nanoTime() - inicioNanos) / 1_000_000;
    }
}
