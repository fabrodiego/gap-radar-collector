package dev.fabrodiego.gapradar.collector.tech;

import java.util.List;

/** @param temSecoes a descrição tinha seções reconhecíveis (Requisitos, Diferenciais...). */
public record Requisitos(List<String> obrigatorias, List<String> desejaveis, boolean temSecoes) {

    public Requisitos {
        obrigatorias = obrigatorias == null ? List.of() : List.copyOf(obrigatorias);
        desejaveis = desejaveis == null ? List.of() : List.copyOf(desejaveis);
    }

    public Requisitos(List<String> obrigatorias, List<String> desejaveis) {
        this(obrigatorias, desejaveis, true);
    }
}
