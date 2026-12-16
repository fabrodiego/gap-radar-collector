package dev.fabrodiego.gapradar.collector.vaga;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.BancoDeTeste;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class RequisitoArquivoTest {

    DataSource ds;
    VagaRepository repo;

    @BeforeEach
    void abrir() {
        ds = BancoDeTeste.novo();
        repo = new VagaRepository(ds);
    }

    Vaga vaga(List<String> obrigatorias, List<String> desejaveis) {
        return Vaga.nova("gupy", "Desenvolvedor Java Júnior", "Acme", "Florianópolis", "SC", "remoto",
                "https://x.com/1", "Java e Spring", null).comClassificacao(obrigatorias, desejaveis);
    }

    @Test
    void salvarArquivaCadaRequisitoComTipoESegmento() {
        Vaga v = vaga(List.of("Java", "Spring", "Java"), List.of("Docker"));
        repo.salvar(v);
        var r = repo.requisitos(v.id());
        assertThat(r).extracting(VagaRepository.Requisito::skill).containsExactly("Docker", "Java", "Spring");
        assertThat(r).extracting(VagaRepository.Requisito::tipo).containsExactly("DESEJAVEL", "OBRIGATORIA",
                "OBRIGATORIA");
        assertThat(r).allSatisfy(x -> {
            assertThat(x.segmento()).isEqualTo("PROGRAMACAO");
            assertThat(x.encerradaEm()).isNull();
        });
    }

    @Test
    void requisitoQueSaiDaVagaContinuaNoArquivo() {
        Vaga v = vaga(List.of("Java"), List.of());
        repo.salvar(v);
        repo.salvar(new Vaga(v.id(), v.fonte(), v.titulo(), v.empresa(), v.cidade(), v.uf(), v.modelo(), v.url(),
                v.descricao(), null, v.coletadaEm(), List.of("Kotlin"), List.of()));
        assertThat(repo.requisitos(v.id())).extracting(VagaRepository.Requisito::skill)
                .containsExactly("Java", "Kotlin");
    }

    @Test
    void encerrarArquivaOsRequisitosEReabrirVoltaAContar() {
        Vaga v = vaga(List.of("Java"), List.of("Docker"));
        repo.salvar(v);
        Instant quando = Instant.parse("2026-12-10T12:00:00Z");
        repo.encerrar(v.id(), quando);
        assertThat(repo.requisitos(v.id())).allSatisfy(x -> assertThat(x.encerradaEm()).isEqualTo(quando));
        // encerrar de novo não troca a data
        repo.encerrar(v.id(), quando.plusSeconds(3600));
        assertThat(repo.requisitos(v.id())).allSatisfy(x -> assertThat(x.encerradaEm()).isEqualTo(quando));
        repo.salvar(v);
        assertThat(repo.requisitos(v.id())).allSatisfy(x -> assertThat(x.encerradaEm()).isNull());
    }

    @Test
    void requisitoNaoTemChaveEstrangeiraEFicaSeAVagaForApagada() {
        Vaga v = vaga(List.of("Java"), List.of());
        repo.salvar(v);
        JdbcClient.create(ds).sql("DELETE FROM coleta.vaga WHERE id=?").param(v.id()).update();
        assertThat(repo.requisitos(v.id())).hasSize(1);
    }
}
