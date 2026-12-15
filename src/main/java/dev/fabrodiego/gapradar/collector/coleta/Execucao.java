package dev.fabrodiego.gapradar.collector.coleta;

/** Um ciclo de coleta. {@code fim} null = ainda não terminou. */
public record Execucao(long id, Long inicio, Long fim, String origem, Integer novas, Integer verificadas,
        Integer encerradas, String erros) {}
