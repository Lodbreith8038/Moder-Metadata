package org.proyecto.adaptacion;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

/**
 * Crea las estrategias con Reflection a partir del nombre de clase escrito en el JSON.
 * La usa SelectorEstrategia al crearse.
 */
public final class CargadorEstrategias {

    /** Privado: no se crean objetos de esta clase, solo se usa crear(). */
    private CargadorEstrategias() {
    }

    /**
     * Busca la clase por su nombre, revisa que cumpla el contrato Estrategia y la crea.
     * Lo llama: el constructor de SelectorEstrategia, una vez por cada clase del JSON.
     *
     * @param <E> entrada: el File que se analiza
     * @param <S> salida: el ResultadoAnalisis
     */
    @SuppressWarnings("unchecked")   // apaga el aviso del cast (Estrategia<E, S>) de abajo
    public static <E, S> Estrategia<E, S> crear(String nombreClase) {
        // 1. Descubrir: buscar la clase por su nombre
        Class<?> clase;
        try {
            clase = Class.forName(nombreClase);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("No existe la clase " + nombreClase, e);
        }

        // 2. Validar: que cumpla el contrato, que no sea abstracta y que tenga constructor sin parámetros
        if (!Estrategia.class.isAssignableFrom(clase)) {
            throw new IllegalArgumentException(nombreClase + " no implementa el contrato Estrategia");
        }
        if (clase.isInterface() || Modifier.isAbstract(clase.getModifiers())) {
            throw new IllegalArgumentException(nombreClase + " es abstracta: no se puede crear");
        }
        Constructor<?> constructor;
        try {
            constructor = clase.getConstructor();
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(nombreClase + " necesita un constructor público sin parámetros", e);
        }

        // 3. Construir: como un new, pero con el nombre que vino del JSON
        try {
            return (Estrategia<E, S>) constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("No se pudo crear " + nombreClase + ": " + e.getMessage(), e);
        }
    }
}
