package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * {@code erros}: fonte -> mensagem, para a tela mostrar "Gupy ✓ Indeed ✗".
 * {@code combinam}: das novas, quantas combinam com o perfil (para a notificação).
 * {@code vagasNovas}: as vagas que entraram nesta coleta, já classificadas (para o aviso no celular).
 */
public record ResultadoColeta(Instant quando, int novas, int combinam, Map<String, Integer> encontradasPorFonte,
        Map<String, String> erros, @com.fasterxml.jackson.annotation.JsonIgnore List<Vaga> vagasNovas) {

    public ResultadoColeta {
        vagasNovas = vagasNovas == null ? List.of() : List.copyOf(vagasNovas);
    }

    public ResultadoColeta(Instant quando, int novas, int combinam, Map<String, Integer> encontradasPorFonte,
            Map<String, String> erros) {
        this(quando, novas, combinam, encontradasPorFonte, erros, List.of());
    }
}
