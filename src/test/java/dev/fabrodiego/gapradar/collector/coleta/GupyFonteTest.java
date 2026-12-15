package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class GupyFonteTest {

    @Test
    void converteRespostaDaApi() throws Exception {
        String json = Files.readString(Path.of("src/test/resources/gupy.json"));
        List<Vaga> vagas = GupyFonte.converter(json);

        assertThat(vagas).hasSize(3);
        Vaga primeira = vagas.get(0);
        assertThat(primeira.fonte()).isEqualTo("gupy");
        assertThat(primeira.titulo()).isEqualTo("Desenvolvedor Delphi");
        assertThat(primeira.modelo()).isEqualTo("remoto");
        assertThat(primeira.url()).startsWith("https://").contains(".gupy.io/");
        assertThat(primeira.publicadaEm()).isNotNull();
        assertThat(primeira.descricao()).doesNotContain("&nbsp;").contains("Aliare");

        Vaga chapeco = vagas.get(1);
        assertThat(chapeco.cidade()).isEqualTo("Chapecó");
        assertThat(chapeco.modelo()).isEqualTo("presencial");
    }

    @Test
    void urlDeBuscaUsaTermoEPaginacao() {
        assertThat(GupyFonte.urlBusca("desenvolvedor júnior", 100).toString())
                .startsWith("https://portal.gupy.io/api/job-search/jobs?jobName=desenvolvedor%20j")
                .endsWith("&limit=100&offset=100");
    }
}
