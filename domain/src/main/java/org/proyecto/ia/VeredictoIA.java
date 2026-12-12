package org.proyecto.ia;

import org.proyecto.analisis.Metadato;

import java.util.List;

/**
 * Resultado del detector: las pistas que indican que el archivo se hizo con IA.
 *
 * Ojo: si no hay pistas NO significa que la imagen sea "real", solo que sus
 * metadatos no dicen nada. Basta con borrar los metadatos para esconder la IA.
 *
 * @param pistas      frases para la persona ("Prompt de Stable Diffusion en...")
 * @param sospechosos los metadatos exactos que provocaron esas pistas (los usa el editor)
 */
public record VeredictoIA(List<String> pistas, List<Metadato> sospechosos) {

    public static VeredictoIA sinEvidencia() {
        return new VeredictoIA(List.of(), List.of());
    }

    public boolean hayEvidencia() {
        return !pistas.isEmpty();
    }
}
