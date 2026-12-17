package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Respostas da API do Eightfold no formato real (encurtadas). */
class MercadoLivreFonteTest {

    static final String BUSCA = """
            {"status":200,"data":{"count":4,"positions":[
             {"id":101,"name":"Desenvolvedor Java Júnior - Mercado Pago","locations":["Sudeste,Brazil",
              "São Paulo, SP, Brasil"],"postedTs":1797360694,"workLocationOption":"hybrid",
              "positionUrl":"/careers/job/101"},
             {"id":102,"name":"Sr Software Engineer - Data","locations":["Sudeste,Brazil"],"postedTs":1797360694,
              "workLocationOption":"onsite"},
             {"id":103,"name":"Desarrollador Java Jr","locations":["CABA, Argentina"],"postedTs":1797360694,
              "workLocationOption":"onsite"},
             {"id":104,"name":"Estágio em Desenvolvimento de Software","locations":["Remote"],"postedTs":1797360694,
              "workLocationOption":"remote"}
            ]}}""";

    static final String DETALHE = """
            {"status":200,"data":{"id":101,"name":"Desenvolvedor Java Júnior - Mercado Pago",
             "jobDescription":"<p>Você vai desenvolver APIs.</p><ul><li>Java e Spring Boot</li><li>SQL</li></ul>",
             "department":"IT","publicUrl":"https://mercadolibre.eightfold.ai/careers/job/101"}}""";

    @Test
    void buscaSoNoBrasilComOLocalMaisPreciso() {
        List<MercadoLivreFonte.Cartao> cartoes = MercadoLivreFonte.cartoes(BUSCA);

        assertThat(cartoes).extracting(MercadoLivreFonte.Cartao::id).containsExactly(101L, 102L);
        Vaga v = cartoes.get(0).comoVaga("");
        assertThat(v.fonte()).isEqualTo("mercadolivre");
        assertThat(v.empresa()).isEqualTo("Mercado Livre");
        assertThat(v.cidade()).isEqualTo("São Paulo");
        assertThat(v.uf()).isEqualTo("SP");
        assertThat(v.modelo()).isEqualTo("hibrido");
        assertThat(v.url()).isEqualTo("https://mercadolibre.eightfold.ai/careers/job/101");
        assertThat(v.publicadaEm()).isNotNull();
        assertThat(cartoes.get(1).comoVaga("").cidade()).as("só a região").isEmpty();
    }

    @Test
    void descricaoViraTextoComArea() {
        assertThat(MercadoLivreFonte.descricao(DETALHE)).contains("Você vai desenvolver APIs.", "- Java e Spring Boot")
                .contains("Área: IT").doesNotContain("<p>");
    }

    @Test
    void abreSoVagaNovaQueNaoECaiNoFiltroPeloTitulo() throws Exception {
        List<URI> pedidos = new ArrayList<>();
        MercadoLivreFonte f = new MercadoLivreFonte(new FiltroVagas(), id -> false, uri -> {
            pedidos.add(uri);
            return uri.getPath().endsWith("position_details") ? DETALHE : BUSCA;
        }, 0);

        List<Vaga> vagas = f.buscar();

        assertThat(vagas).extracting(Vaga::titulo).containsExactly("Desenvolvedor Java Júnior - Mercado Pago");
        assertThat(vagas.get(0).descricao()).contains("Java e Spring Boot");
        // a vaga sênior é descartada pelo título, sem abrir o detalhe
        assertThat(pedidos).filteredOn(u -> u.getPath().endsWith("position_details")).hasSize(1);
        // menos de 10 resultados: uma página por termo
        assertThat(pedidos).filteredOn(u -> u.getPath().endsWith("search"))
                .hasSize(MercadoLivreFonte.TERMOS.size());
    }

    @Test
    void naoAbreDeNovoNaProximaColetaODetalheQueJaAbriu() throws Exception {
        List<URI> detalhes = new ArrayList<>();
        MercadoLivreFonte f = new MercadoLivreFonte(new FiltroVagas(), id -> false, uri -> {
            if (uri.getPath().endsWith("position_details")) {
                detalhes.add(uri);
                return DETALHE;
            }
            return BUSCA;
        }, 0);

        f.buscar();
        f.buscar(); // a vaga não foi gravada (recusada pelo filtro, por exemplo), mas já foi aberta

        assertThat(detalhes).hasSize(1);
    }

    @Test
    void mercadoLivreEntraDeQualquerCidadeDoBrasil() {
        FiltroVagas filtro = new FiltroVagas();
        Vaga sp = MercadoLivreFonte.cartoes(BUSCA).get(0).comoVaga("Desenvolvimento de APIs em Java. Nível júnior.");
        assertThat(filtro.aceita(sp)).isTrue();

        Vaga outraEmpresa = Vaga.nova("gupy", sp.titulo(), "Outra", "São Paulo", "SP", "hibrido",
                "https://x.gupy.io/jobs/1", sp.descricao(), sp.publicadaEm());
        assertThat(filtro.aceita(outraEmpresa)).isFalse();
    }
}
