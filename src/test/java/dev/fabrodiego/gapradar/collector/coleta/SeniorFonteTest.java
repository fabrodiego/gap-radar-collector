package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Respostas da API do Portal de Talentos da Senior no formato real (encurtadas). */
class SeniorFonteTest {

    static final String LISTA = """
            {"totalPages":1,"totalElements":4,"contents":[
             {"vacancy":{"id":"aaaa-1","title":"29001 | Pessoa Desenvolvedora Java Júnior","jobModel":["HYBRID"],
               "localization":{"city":"São José","province":"SC","country":"Brasil"},
               "publication":{"startDate":"2026-12-10","endDate":"2027-01-31"}},
              "company":{"id":"af20908f-a8d3-4133-9537-c6e32b13d5aa","name":"INTELBRAS","tenant":"intelbras"}},
             {"vacancy":{"id":"aaaa-2","title":"28921 - Pessoa Líder de Produção","jobModel":[],
               "localization":{"city":"São José","province":"SC"},"publication":{"startDate":"2026-12-10"}},
              "company":{"id":"af20908f-a8d3-4133-9537-c6e32b13d5aa","name":"INTELBRAS","tenant":"intelbras"}},
             {"vacancy":{"id":"aaaa-3","title":"DESENVOLVEDOR PLENO","jobModel":["REMOTE"],
               "localization":{"city":"Brasil"},"publication":{"startDate":"2026-12-12"}},
              "company":{"id":"c-2","name":"EMPRESA EXEMPLO","tenant":"exemplo"}},
             {"vacancy":{"id":"aaaa-4","title":"Desenvolvedor Júnior","jobModel":["IN_PERSON"],
               "localization":{"city":"PORTO ALEGRE","province":"RS"},"publication":{"startDate":"2026-12-12"}},
              "company":{"id":"c-3","name":"Outra","tenant":"outra"}}
            ]}""";

    static final String DETALHE = """
            {"vacancy":{"id":"aaaa-1","hiringRegime":"CLT","about":{"description":
              "<div><strong>No seu dia a dia:</strong></div><ul><li>Java, Spring Boot e PostgreSQL</li></ul>"}},
             "company":{"name":"INTELBRAS"}}""";

    static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void converteAListaComLocalModeloELinkDaEmpresa() {
        List<SeniorFonte.Cartao> c = SeniorFonte.cartoes(JSON.readTree(LISTA));

        assertThat(c).hasSize(4);
        Vaga intelbras = c.get(0).comoVaga("");
        assertThat(intelbras.fonte()).isEqualTo("senior");
        assertThat(intelbras.titulo()).as("sem o código interno").isEqualTo("Pessoa Desenvolvedora Java Júnior");
        assertThat(intelbras.empresa()).isEqualTo("Intelbras");
        assertThat(intelbras.cidade()).isEqualTo("São José");
        assertThat(intelbras.uf()).isEqualTo("SC");
        assertThat(intelbras.modelo()).isEqualTo("hibrido");
        assertThat(intelbras.url()).isEqualTo("https://intelbras.portaldetalentos.senior.com.br/vacancy/aaaa-1");
        assertThat(intelbras.publicadaEm()).isNotNull();

        assertThat(c.get(1).titulo()).isEqualTo("Pessoa Líder de Produção");
        Vaga remota = c.get(2).comoVaga("");
        assertThat(remota.modelo()).isEqualTo("remoto");
        assertThat(remota.empresa()).isEqualTo("Empresa Exemplo");
        assertThat(c.get(3).comoVaga("").modelo()).isEqualTo("presencial");
    }

    @Test
    void descricaoViraTextoComContrato() {
        assertThat(SeniorFonte.descricao(DETALHE)).contains("No seu dia a dia:", "- Java, Spring Boot e PostgreSQL")
                .contains("Contrato: CLT").doesNotContain("<div>");
    }

    @Test
    void listaPorPostEAbreSoVagaQuePassaNoAnuncio() throws Exception {
        List<String> detalhes = new ArrayList<>();
        List<String> buscas = new ArrayList<>();
        SeniorFonte f = new SeniorFonte(new FiltroVagas(), id -> false, (uri, json) -> {
            if (uri.getPath().endsWith("findVacancyById")) {
                detalhes.add(json);
                return DETALHE;
            }
            buscas.add(json);
            return LISTA;
        }, 0);

        List<Vaga> vagas = f.buscar();

        // Líder de Produção (outra área) e Porto Alegre (fora da região) caem sem abrir o detalhe
        assertThat(vagas).extracting(Vaga::titulo).containsExactly("Pessoa Desenvolvedora Java Júnior",
                "DESENVOLVEDOR PLENO");
        assertThat(detalhes).containsExactly("{\"id\":\"aaaa-1\"}", "{\"id\":\"aaaa-3\"}");
        assertThat(buscas).hasSize(SeniorFonte.EMPRESAS.size() + SeniorFonte.TERMOS.size());
        assertThat(buscas.get(0)).contains("\"companies\":[{\"id\":\"af20908f-a8d3-4133-9537-c6e32b13d5aa\"}]");
        assertThat(buscas.get(1)).contains("\"filter\":\"desenvolvedor\"");
    }
}
