package org.proyecto.adaptacion;

/**
 * Ficha con lo que midió el Monitor en los últimos archivos.
 * La crea Monitor.contexto(); la usan SelectorEstrategia y Regla para decidir.
 *
 * @param latenciaMediaMs cuántos milisegundos tardó cada archivo, en promedio
 * @param tasaError       parte de los archivos que falló: 0.2 = 1 de cada 5
 * @param muestras        de cuántos archivos salen esas medidas
 */
public record Contexto(double latenciaMediaMs, double tasaError, int muestras) {

    /** Ficha en cero, para cuando aún no hay archivos. Lo llama: Monitor.contexto(). */
    public static Contexto inicial() {
        return new Contexto(0, 0, 0);
    }

    /** Pasa la tasa de error a porcentaje (0.2 -> 20). Lo llama: SelectorEstrategia.medidas(). */
    public double porcentajeError() {
        return tasaError * 100;
    }
}
