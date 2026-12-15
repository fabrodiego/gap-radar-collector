package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.BancoDeTeste;
import dev.fabrodiego.gapradar.collector.tech.DicionarioTech;
import dev.fabrodiego.gapradar.collector.tech.ExtratorTech;
import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import dev.fabrodiego.gapradar.collector.vaga.VagaRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class CicloELimpezaTest {

    static final String UUID1 = "11111111-1111-1111-1111-111111111111";

    DataSource ds;
    VagaRepository repo;
    ExecucaoRepository execucoes;
    static final List<String> NOMES = List.of("Alfa", "Bravo", "Charlie", "Delta", "Eco", "Foxtrot");
    int contador;
    List<String> eventos = new ArrayList<>();

    @BeforeEach
    void abrir() {
        ds = BancoDeTeste.novo();
        repo = new VagaRepository(ds);
        execucoes = new ExecucaoRepository(ds);
    }

    Vaga vaga(String url, String titulo, String empresa) {
        return Vaga.nova("teste", titulo, empresa, "", "", "remoto", url,
                "Desenvolvimento com Java e Spring para uma equipe de produto", null);
    }

    VagasEncerradas limpeza(Function<String, VagasEncerradas.Resposta> resposta) {
        return new VagasEncerradas(repo, (uri, cab) -> {
            eventos.add("limpeza");
            return resposta.apply(uri.toString());
        }, 0);
    }

    Vaga abrirVaga(String url) {
        String nome = NOMES.get(contador++ % NOMES.size());
        Vaga v = vaga(url, "Desenvolvedor Java Júnior " + nome, "Empresa " + nome);
        repo.salvar(v);
        return v;
    }

    Long encerradaEm(String id) {
        return JdbcClient.create(ds).sql("SELECT encerrada_em FROM coleta.vaga WHERE id=?").param(id)
                .query(Long.class).optional().orElse(null);
    }

    long total() {
        return JdbcClient.create(ds).sql("SELECT COUNT(*) FROM coleta.vaga").query(Long.class).single();
    }

    @Test
    void encerraPor404E410ETextoDeEncerradaENaoApagaNada() {
        Vaga gh404 = abrirVaga("https://boards.greenhouse.io/acme/jobs/1");
        Vaga lever410 = abrirVaga("https://jobs.lever.co/acme/" + UUID1);
        Vaga inhireFechada = abrirVaga("https://acme.inhire.app/vagas/22222222-2222-2222-2222-222222222222");
        Vaga ghAberta = abrirVaga("https://boards.greenhouse.io/acme/jobs/2");
        Vaga inhireAberta = abrirVaga("https://acme.inhire.app/vagas/33333333-3333-3333-3333-333333333333");
        var encerradas = limpeza(url -> {
            if (url.endsWith("/jobs/1")) {
                return new VagasEncerradas.Resposta(404, "", null);
            }
            if (url.contains(UUID1)) {
                return new VagasEncerradas.Resposta(410, "", null);
            }
            if (url.contains("22222222")) {
                return new VagasEncerradas.Resposta(200, "{\"status\":\"closed\"}", null);
            }
            if (url.contains("33333333")) {
                return new VagasEncerradas.Resposta(200, "{\"status\":\"published\"}", null);
            }
            return new VagasEncerradas.Resposta(200, "{}", null);
        });

        assertThat(encerradas.conferir()).isEqualTo(3);
        assertThat(encerradas.ultimasVerificadas()).isEqualTo(5);
        for (Vaga v : List.of(gh404, lever410, inhireFechada)) {
            assertThat(repo.aberta(v.id())).isFalse();
            assertThat(encerradaEm(v.id())).isNotNull();
        }
        for (Vaga v : List.of(ghAberta, inhireAberta)) {
            assertThat(repo.aberta(v.id())).isTrue();
            assertThat(encerradaEm(v.id())).isNull();
        }
        assertThat(total()).isEqualTo(5);
    }

    @Test
    void cicloLimpaAntesDeColetarEGravaExecucao() {
        abrirVaga("https://boards.greenhouse.io/acme/jobs/1");
        abrirVaga("https://boards.greenhouse.io/acme/jobs/2");
        var encerradas = limpeza(url -> url.endsWith("/jobs/1") ? new VagasEncerradas.Resposta(404, "", null)
                : new VagasEncerradas.Resposta(200, "{}", null));
        FonteVagas fonte = new FonteVagas() {
            public String nome() {
                return "fake";
            }

            public List<Vaga> buscar() {
                eventos.add("coleta");
                return List.of(vaga("https://x.com/a", "Desenvolvedor Java Júnior", "Acme"),
                        vaga("https://x.com/b", "Analista de QA Júnior", "Beta"),
                        vaga("https://x.com/c", "Gerente Sênior de Vendas", "Gama"));
            }
        };
        FonteVagas quebrada = new FonteVagas() {
            public String nome() {
                return "quebrada";
            }

            public List<Vaga> buscar() {
                throw new IllegalStateException("fora do ar");
            }
        };
        var servico = new ColetaService(List.of(fonte, quebrada), new FiltroVagas(),
                new ExtratorTech(new DicionarioTech()), repo, execucoes, encerradas, Runnable::run);

        long id = servico.iniciar("MANUAL");

        assertThat(eventos).containsSubsequence("limpeza", "coleta");
        assertThat(eventos.indexOf("coleta")).isGreaterThan(eventos.lastIndexOf("limpeza"));
        var e = execucoes.ultima().orElseThrow();
        assertThat(e.id()).isEqualTo(id);
        assertThat(e.fim()).isNotNull();
        assertThat(e.novas()).isEqualTo(2);
        assertThat(e.verificadas()).isEqualTo(2);
        assertThat(e.encerradas()).isEqualTo(1);
        assertThat(e.erros()).contains("quebrada: fora do ar");
        assertThat(servico.rodando()).isFalse();
        var dev = vaga("https://x.com/a", "x", "x");
        assertThat(repo.segmento(dev.id())).isEqualTo("PROGRAMACAO");
        assertThat(repo.segmento(vaga("https://x.com/b", "x", "x").id())).isEqualTo("QA");
    }

    @Test
    void vagaEncerradaQueReaparecenaColetaEReaberta() {
        Vaga v = abrirVaga("https://boards.greenhouse.io/acme/jobs/1");
        repo.encerrar(v.id(), Instant.now());
        assertThat(repo.aberta(v.id())).isFalse();

        FonteVagas fonte = new FonteVagas() {
            public String nome() {
                return "fake";
            }

            public List<Vaga> buscar() {
                return List.of(v.comModelo("remoto"));
            }
        };
        var servico = new ColetaService(List.of(fonte), new FiltroVagas(), new ExtratorTech(new DicionarioTech()),
                repo, execucoes, limpeza(u -> new VagasEncerradas.Resposta(200, "{}", null)), Runnable::run);
        servico.iniciar("AGENDADA");

        assertThat(repo.aberta(v.id())).isTrue();
        assertThat(encerradaEm(v.id())).isNull();
        assertThat(total()).isEqualTo(1);
    }
}
