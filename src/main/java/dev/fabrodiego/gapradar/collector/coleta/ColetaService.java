package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.tech.ExtratorTech;
import dev.fabrodiego.gapradar.collector.tech.Requisitos;
import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import dev.fabrodiego.gapradar.collector.vaga.VagaRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Um ciclo = limpeza (vagas que saíram do ar) e depois coleta. Só um por vez. */
@Service
public class ColetaService {

    private static final Logger log = LoggerFactory.getLogger(ColetaService.class);

    /** Já existe um ciclo rodando. */
    public static class ColetaEmAndamentoException extends RuntimeException {
        public ColetaEmAndamentoException() {
            super("Já existe uma coleta rodando.");
        }
    }

    private final List<FonteVagas> fontes;
    private final FiltroVagas filtro;
    private final ExtratorTech extrator;
    private final VagaRepository repo;
    private final ExecucaoRepository execucoes;
    private final VagasEncerradas encerradas;
    private final Executor executor;
    private final AtomicBoolean rodando = new AtomicBoolean();

    public ColetaService(List<FonteVagas> fontes, FiltroVagas filtro, ExtratorTech extrator, VagaRepository repo,
            ExecucaoRepository execucoes, VagasEncerradas encerradas, Executor coletaExecutor) {
        this.fontes = fontes;
        this.filtro = filtro;
        this.extrator = extrator;
        this.repo = repo;
        this.execucoes = execucoes;
        this.encerradas = encerradas;
        this.executor = coletaExecutor;
    }

    @EventListener(ApplicationReadyEvent.class)
    void fecharOrfas() {
        int n = execucoes.fecharOrfas(System.currentTimeMillis());
        if (n > 0) {
            log.warn("{} execução(ões) ficaram sem fim e foram fechadas", n);
        }
    }

    public boolean rodando() {
        return rodando.get();
    }

    /** Registra a execução e roda o ciclo em outra thread. @throws ColetaEmAndamentoException se já há uma. */
    public long iniciar(String origem) {
        if (!rodando.compareAndSet(false, true)) {
            throw new ColetaEmAndamentoException();
        }
        long id;
        try {
            id = execucoes.iniciar(origem, System.currentTimeMillis());
            executor.execute(() -> ciclo(id));
        } catch (RuntimeException e) {
            rodando.set(false);
            throw e;
        }
        return id;
    }

    void ciclo(long id) {
        int verificadas = 0;
        int fechadas = 0;
        int novas = 0;
        Map<String, String> erros = new LinkedHashMap<>();
        try {
            try {
                fechadas = encerradas.conferir();
                verificadas = encerradas.ultimasVerificadas();
            } catch (RuntimeException e) {
                log.warn("Limpeza falhou", e);
                erros.put("limpeza", mensagem(e));
            }
            novas = coletar(erros);
        } catch (RuntimeException e) {
            log.error("Ciclo falhou", e);
            erros.put("ciclo", mensagem(e));
        } finally {
            try {
                execucoes.finalizar(id, System.currentTimeMillis(), novas, verificadas, fechadas, juntar(erros));
            } finally {
                rodando.set(false);
            }
        }
        log.info("Ciclo {}: {} verificadas, {} encerradas, {} novas, erros {}", id, verificadas, fechadas, novas, erros);
    }

    /** Busca em todas as fontes; uma fonte com erro não impede as outras. */
    int coletar(Map<String, String> erros) {
        int novas = 0;
        for (FonteVagas fonte : fontes) {
            if (!fonte.ativa()) {
                continue;
            }
            try {
                for (Vaga v : fonte.buscar()) {
                    if (!filtro.aceita(v)) {
                        continue;
                    }
                    if (repo.salvar(classificar(filtro.gringa(v) ? v.comModelo("exterior") : v))) {
                        novas++;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                erros.put(fonte.nome(), "interrompido");
                break;
            } catch (Exception e) {
                log.warn("Fonte {} falhou", fonte.nome(), e);
                erros.put(fonte.nome(), mensagem(e));
            }
        }
        return novas;
    }

    public Vaga classificar(Vaga v) {
        Requisitos req = extrator.extrair(v.titulo() + "\n" + v.descricao());
        return v.comClassificacao(req.obrigatorias(), req.desejaveis());
    }

    /** Colar vaga: não passa pelo filtro. Devolve o id da vaga gravada (ou da que já existia). */
    public String importar(Vaga bruta) {
        Vaga v = classificar(bruta);
        if (repo.buscar(v.id()).isEmpty()) {
            var igual = repo.parecida(v);
            if (igual.isPresent()) {
                return igual.get().id();
            }
        }
        repo.salvar(v);
        return v.id();
    }

    private static String mensagem(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static String juntar(Map<String, String> erros) {
        if (erros.isEmpty()) {
            return null;
        }
        List<String> l = new ArrayList<>();
        erros.forEach((k, v) -> l.add(k + ": " + v));
        return String.join("; ", l);
    }
}
