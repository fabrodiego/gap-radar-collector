package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class RemotarFonteTest {

    @Test
    void converteRespostaDaApi() throws Exception {
        String json = Files.readString(Path.of("src/test/resources/remotar.json"));
        List<Vaga> vagas = RemotarFonte.converter(json);

        assertThat(vagas).hasSize(3);
        Vaga laravel = vagas.get(0);
        assertThat(laravel.fonte()).isEqualTo("remotar");
        assertThat(laravel.titulo()).isEqualTo("Desenvolvedor(a) Back-End Laravel Júnior");
        assertThat(laravel.empresa()).isEqualTo("VExpenses");
        assertThat(laravel.modelo()).isEqualTo("remoto");
        assertThat(laravel.url()).startsWith("https://vexpenses.gupy.io/job/");
        assertThat(laravel.publicadaEm()).isNotNull();
        assertThat(laravel.descricao()).doesNotContain("<p>").contains("Júnior");

        Vaga hibrida = vagas.get(1);
        assertThat(hibrida.modelo()).isEqualTo("hibrido");
        assertThat(hibrida.cidade()).isEqualTo("Porto Alegre");
        assertThat(hibrida.uf()).isEqualTo("RS");
    }

    @Test
    void etiquetasDoRemotarEntramNaDescricaoParaOFiltroVerONivel() throws Exception {
        String json = Files.readString(Path.of("src/test/resources/remotar.json"));
        Vaga v = RemotarFonte.converter(json).get(2);
        assertThat(v.descricao()).contains("Etiquetas: ").contains("Júnior").contains("100% Remoto");
    }

    @Test
    void salarioDoRemotarViraLinhaNaDescricao() {
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        assertThat(RemotarFonte.salarioInformado(json.readTree("{\"from\":3000,\"to\":4500,\"currency\":\"BRL\"}")))
                .isEqualTo("\nSalário: R$ 3.000 a R$ 4.500");
        assertThat(RemotarFonte.salarioInformado(json.readTree("{\"from\":0,\"to\":0,\"currency\":\"BRL\"}"))).isEmpty();
        assertThat(RemotarFonte.salarioInformado(json.readTree("{\"from\":2000,\"to\":0,\"currency\":\"USD\"}"))).isEmpty();
    }

    @Test
    void paginaSeguinteSoQuandoAApiDizQueTem() {
        assertThat(RemotarFonte.temProxima("{\"meta\":{\"current_page\":1,\"last_page\":3}}")).isTrue();
        assertThat(RemotarFonte.temProxima("{\"meta\":{\"current_page\":3,\"last_page\":3}}")).isFalse();
        assertThat(RemotarFonte.urlBusca("desenvolvedor júnior", 2).toString())
                .isEqualTo("https://api.remotar.com.br/jobs?search=desenvolvedor%20j%C3%BAnior&page=2");
    }
}
