package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.BancoDeTeste;
import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class JSearchFonteTest {

    final DataSource banco = BancoDeTeste.novo();

    JSearchFonte fonte(String chave) {
        return new JSearchFonte(chave, new JSearchFonte.CotaNoBanco(banco));
    }

    @Test
    void converteVagasDoGoogleComOSiteDeOrigem() throws Exception {
        List<Vaga> vagas = JSearchFonte.converter(Files.readString(Path.of("src/test/resources/jsearch.json")));

        assertThat(vagas).hasSize(2); // a 3ª não tem link nem data
        Vaga linkedin = vagas.get(0);
        assertThat(linkedin.fonte()).isEqualTo("linkedin");
        assertThat(linkedin.titulo()).isEqualTo("Desenvolvedor Java Júnior");
        assertThat(linkedin.empresa()).isEqualTo("Empresa Exemplo");
        assertThat(linkedin.modelo()).isEqualTo("remoto");
        assertThat(linkedin.url()).isEqualTo("https://www.linkedin.com/jobs/view/4100000001");
        assertThat(linkedin.publicadaEm()).isNotNull();
        assertThat(linkedin.descricao()).contains("- Java").contains("Salário: R$ 3.500 a R$ 4.500");

        Vaga indeed = vagas.get(1);
        assertThat(indeed.fonte()).isEqualTo("indeed");
        assertThat(indeed.modelo()).isEqualTo("hibrido");
        assertThat(indeed.cidade()).isEqualTo("Florianópolis");
        assertThat(indeed.uf()).isEqualTo("SC");
        // a API v2 manda a data como texto ("há 3 dias")
        assertThat(indeed.publicadaEm()).isBetween(java.time.Instant.now().minus(java.time.Duration.ofDays(4)),
                java.time.Instant.now().minus(java.time.Duration.ofDays(2)));
    }

    @Test
    void vagaSemDataNaoEntra() {
        // o Google omite a data de anúncios velhos (apareceu vaga de 2023 assim)
        String json = """
                {"data":{"jobs":[{"job_title":"Desenvolvedor BackEnd Java Jr","employer_name":"E",
                  "job_publisher":"Indeed","job_apply_link":"https://br.indeed.com/viewjob?jk=1",
                  "job_description":"Java","job_is_remote":true,"job_posted_at":null,
                  "job_posted_at_datetime_utc":null}]}}
                """;
        assertThat(JSearchFonte.converter(json)).isEmpty();
    }

    @Test
    void urlDeBuscaNoBrasilDaUltimaSemana() {
        assertThat(JSearchFonte.urlBusca("desenvolvedor júnior remoto").toString())
                .startsWith("https://jsearch.p.rapidapi.com/search-v2?query=desenvolvedor%20j")
                .contains("&country=br").contains("&date_posted=week").contains("&num_pages=1")
                .doesNotContain("page=1&");
    }

    @Test
    void termosDoDiaUsamACotaQueSobrouEFazemRodizio() {
        LocalDate dia1 = LocalDate.of(2026, 12, 1);
        // começo do mês: 180 / 31 dias = 5 por dia, os dois fixos primeiro
        assertThat(JSearchFonte.termosDoDia(dia1, 0)).hasSize(5)
                .startsWith("desenvolvedor júnior remoto", "desenvolvedor júnior em Florianópolis");
        assertThat(JSearchFonte.termosDoDia(dia1, 0)).doesNotHaveDuplicates()
                .isNotEqualTo(JSearchFonte.termosDoDia(dia1.plusDays(1), 0)); // o rodízio anda
        // fim do mês com cota sobrando (PC desligado vários dias): usa mais, até 8
        assertThat(JSearchFonte.termosDoDia(LocalDate.of(2026, 11, 30), 12)).hasSize(8);
        // cota quase no fim: o que der, e nada abaixo do mínimo
        assertThat(JSearchFonte.termosDoDia(LocalDate.of(2026, 11, 20), 176)).hasSize(3);
        assertThat(JSearchFonte.termosDoDia(LocalDate.of(2026, 11, 20), 178)).isEmpty();
    }

    @Test
    void semChaveNaoBusca() {
        JSearchFonte f = fonte(null);
        assertThat(f.ativa(LocalDate.of(2026, 11, 28))).isFalse();
    }

    @Test
    void buscaUmaVezPorDiaEParaAntesDoLimiteDoPlanoGratis() {
        LocalDate hoje = LocalDate.of(2026, 11, 28);
        JSearchFonte f = fonte("chave-teste");
        assertThat(f.ativa(hoje)).isTrue();

        f.registrar(hoje, JSearchFonte.MAXIMO_POR_DIA);
        assertThat(f.ativa(hoje)).as("já buscou hoje").isFalse();
        assertThat(f.ativa(hoje.plusDays(1))).isTrue();

        // o uso fica no banco: outro objeto (deploy novo, container reiniciado) vê o mesmo uso
        JSearchFonte depois = fonte("chave-teste");
        assertThat(depois.ativa(hoje)).isFalse();

        for (int d = 1; d <= 50; d++) {
            depois.registrar(hoje.withDayOfMonth(1).plusDays(d % 28), JSearchFonte.MAXIMO_POR_DIA);
        }
        assertThat(depois.pedidosNoMes(hoje)).isGreaterThan(JSearchFonte.LIMITE_MENSAL);
        assertThat(depois.ativa(hoje.withDayOfMonth(29))).as("passou do limite do mês").isFalse();
        assertThat(depois.ativa(LocalDate.of(2026, 12, 1))).as("mês novo zera").isTrue();
    }
}
