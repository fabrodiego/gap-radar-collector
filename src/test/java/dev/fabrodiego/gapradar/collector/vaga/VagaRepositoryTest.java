package dev.fabrodiego.gapradar.collector.vaga;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.BancoDeTeste;
import dev.fabrodiego.gapradar.collector.coleta.ExecucaoRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VagaRepositoryTest {

    VagaRepository repo;
    ExecucaoRepository execucoes;

    @BeforeEach
    void abrir() {
        var ds = BancoDeTeste.novo();
        repo = new VagaRepository(ds);
        execucoes = new ExecucaoRepository(ds);
    }

    Vaga vaga(String url, String titulo, String empresa) {
        return Vaga.nova("gupy", titulo, empresa, "Florianópolis", "SC", "hibrido", url, "Java e Spring", null);
    }

    @Test
    void gravaComSegmentoEAberta() {
        Vaga v = vaga("https://x.com/1", "Desenvolvedor Java Júnior", "Acme");
        assertThat(repo.salvar(v.comClassificacao(List.of("Java"), List.of("Docker")))).isTrue();
        assertThat(repo.segmento(v.id())).isEqualTo("PROGRAMACAO");
        assertThat(repo.aberta(v.id())).isTrue();
        assertThat(repo.buscar(v.id()).orElseThrow().obrigatorias()).containsExactly("Java");
    }

    @Test
    void vagaRepetidaFazUpsertPeloId() {
        Vaga v = vaga("https://x.com/1", "Desenvolvedor Java", "Acme");
        assertThat(repo.salvar(v)).isTrue();
        Vaga editada = new Vaga(v.id(), v.fonte(), "Desenvolvedor Java Pleno", "Acme", "Florianópolis", "SC", "remoto",
                v.url(), v.descricao(), null, v.coletadaEm(), List.of("Spring"), List.of());
        assertThat(repo.salvar(editada)).isFalse();
        var lida = repo.buscar(v.id()).orElseThrow();
        assertThat(lida.titulo()).isEqualTo("Desenvolvedor Java Pleno");
        assertThat(lida.obrigatorias()).containsExactly("Spring");
    }

    @Test
    void mesmaEmpresaECargoEmOutroSiteGuardaOLink() {
        Vaga a = vaga("https://x.com/1", "Desenvolvedor Java", "Acme");
        Vaga b = vaga("https://y.com/9", "Desenvolvedor Java", "Acme");
        assertThat(repo.salvar(a)).isTrue();
        assertThat(repo.salvar(b)).isFalse();
        assertThat(repo.buscar(b.id())).isEmpty();
        assertThat(repo.tambemEm(a.id())).contains("https://y.com/9");
    }

    @Test
    void encerrarMarcaAbertaFalseENaoApaga() {
        Vaga v = vaga("https://x.com/1", "Desenvolvedor Java", "Acme");
        repo.salvar(v);
        Instant agora = Instant.now();
        assertThat(repo.abertasParaConferir(agora, 10)).hasSize(1);
        repo.encerrar(v.id(), agora);
        assertThat(repo.aberta(v.id())).isFalse();
        assertThat(repo.buscar(v.id())).isPresent();
        assertThat(repo.abertasParaConferir(agora.plusSeconds(60), 10)).isEmpty();
        // a vaga voltou a aparecer na coleta: reabre
        repo.salvar(v);
        assertThat(repo.aberta(v.id())).isTrue();
    }

    @Test
    void registraExecucao() {
        long id = execucoes.iniciar("MANUAL", 1000);
        assertThat(execucoes.ultima().orElseThrow().fim()).isNull();
        execucoes.finalizar(id, 2000, 3, 10, 1, null);
        var e = execucoes.ultima().orElseThrow();
        assertThat(e.id()).isEqualTo(id);
        assertThat(e.novas()).isEqualTo(3);
        assertThat(e.origem()).isEqualTo("MANUAL");
        assertThat(e.fim()).isEqualTo(2000);
    }
}
