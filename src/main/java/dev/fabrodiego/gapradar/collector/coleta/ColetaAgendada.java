package dev.fabrodiego.gapradar.collector.coleta;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** A cada 8 horas (0h, 8h e 16h): limpeza e depois coleta. */
@Component
public class ColetaAgendada {

    static final String CRON = "0 0 0/8 * * *";

    private static final Logger log = LoggerFactory.getLogger(ColetaAgendada.class);

    private final ColetaService coleta;

    public ColetaAgendada(ColetaService coleta) {
        this.coleta = coleta;
    }

    @Scheduled(cron = CRON, zone = "America/Sao_Paulo")
    public void agendada() {
        try {
            coleta.iniciar("AGENDADA");
        } catch (ColetaService.ColetaEmAndamentoException e) {
            log.info("Agenda ignorada: já há uma coleta rodando");
        }
    }
}
