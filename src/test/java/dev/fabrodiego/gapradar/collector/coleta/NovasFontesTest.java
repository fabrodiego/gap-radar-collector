package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Greenhouse, Lever e Trampos.co, com as respostas das APIs no formato real (encurtadas). */
class NovasFontesTest {

    static final String GREENHOUSE = """
            {"jobs":[
             {"absolute_url":"https://job-boards.greenhouse.io/stone/jobs/1","title":"Desenvolvedor Java Júnior",
              "company_name":"Stone","location":{"name":"Remoto"},"first_published":"2026-11-20T10:00:00-03:00",
              "updated_at":"2026-11-21T10:00:00-03:00",
              "content":"&lt;p&gt;Requisitos:&lt;/p&gt;&lt;ul&gt;&lt;li&gt;Java e Spring&lt;/li&gt;&lt;/ul&gt;"},
             {"absolute_url":"https://job-boards.greenhouse.io/stone/jobs/2","title":"Estágio em Desenvolvimento",
              "company_name":"Stone","location":{"name":"Florianópolis - SC (Híbrido)"},"first_published":null,
              "updated_at":"2026-11-22T10:00:00-03:00","content":"&lt;p&gt;Estágio&lt;/p&gt;"},
             {"absolute_url":"https://job-boards.greenhouse.io/stone/jobs/3","title":"Analista de Dados",
              "company_name":"Stone","location":{"name":"São Paulo/SP"},"content":""}
            ]}""";

    @Test
    void listasDoRepositorioTemAsEmpresasPedidas() {
        // em produção a imagem copia os empresas-*.txt e eles valem no lugar da lista padrão do código
        assertThat(ListaEmpresas.ler(Path.of("empresas-greenhouse.txt"), java.util.Map.of(), GreenhouseFonte.LINK))
                .containsEntry("ifoodcarreiras", "iFood").containsKeys(GreenhouseFonte.PADRAO.keySet().toArray(String[]::new));
    }

    @Test
    void greenhouseConverteVagasComLocalEDescricao() {
        List<Vaga> vagas = GreenhouseFonte.converter(GREENHOUSE, "");

        assertThat(vagas).hasSize(3);
        Vaga remota = vagas.get(0);
        assertThat(remota.fonte()).isEqualTo("greenhouse");
        assertThat(remota.empresa()).isEqualTo("Stone");
        assertThat(remota.modelo()).isEqualTo("remoto");
        assertThat(remota.url()).isEqualTo("https://job-boards.greenhouse.io/stone/jobs/1");
        assertThat(remota.descricao()).contains("Requisitos:", "- Java e Spring").doesNotContain("&lt;", "<p>");
        assertThat(remota.publicadaEm()).isNotNull();

        Vaga floripa = vagas.get(1);
        assertThat(floripa.modelo()).isEqualTo("hibrido");
        assertThat(floripa.cidade()).isEqualTo("Florianópolis");
        assertThat(floripa.uf()).isEqualTo("SC");
        assertThat(floripa.publicadaEm()).as("sem first_published, vale updated_at").isNotNull();

        assertThat(vagas.get(2).cidade()).isEqualTo("São Paulo");
        assertThat(vagas.get(2).uf()).isEqualTo("SP");
        assertThat(vagas.get(2).modelo()).isEqualTo("presencial");
    }

    @Test
    void localEscritoReconheceRemotoDoBrasilEDescartaRemotoDeOutroPais() {
        assertThat(LocalEscrito.de("Brasil").modelo()).isEqualTo("remoto");
        assertThat(LocalEscrito.de("Remote - Brazil").modelo()).isEqualTo("remoto");
        assertThat(LocalEscrito.de("100% Home Office").modelo()).isEqualTo("remoto");
        assertThat(LocalEscrito.de("Remote - US").modelo()).isEqualTo("presencial");
        assertThat(LocalEscrito.de("Remote, Mexico").modelo()).isEqualTo("presencial");
        assertThat(LocalEscrito.de("Florianópolis, SC")).isEqualTo(new LocalEscrito("presencial", "Florianópolis", "SC"));
        assertThat(LocalEscrito.de("")).isEqualTo(new LocalEscrito("presencial", "", ""));
    }

    @Test
    void listaDeEmpresasAceitaCodigoLinkENome() {
        String texto = """
                # empresas
                stone
                https://job-boards.greenhouse.io/c6bank
                https://boards.greenhouse.io/embed/job_board?for=xpinc  # XP
                ciandt CI&T
                inválida!
                stone
                """;
        assertThat(ListaEmpresas.ler(texto, GreenhouseFonte.LINK))
                .containsExactly(java.util.Map.entry("stone", ""), java.util.Map.entry("c6bank", ""),
                        java.util.Map.entry("xpinc", ""), java.util.Map.entry("ciandt", "CI&T"));
        assertThat(ListaEmpresas.ler("https://jobs.lever.co/neon/abc", LeverFonte.LINK)).containsOnlyKeys("neon");
    }

    @Test
    void greenhouseLeArquivoEUmaEmpresaComErroNaoDerrubaAsOutras(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve(GreenhouseFonte.ARQUIVO), "stone\nsaiu-do-greenhouse\n");
        List<URI> pedidos = new ArrayList<>();
        var fonte = new GreenhouseFonte(home.toString(), (uri, empresa) -> {
            pedidos.add(uri);
            if (empresa.equals("saiu-do-greenhouse")) {
                throw new IOException("HTTP 404");
            }
            return GREENHOUSE;
        });

        assertThat(fonte.buscar()).hasSize(3);
        assertThat(pedidos).extracting(URI::toString).containsExactly(
                "https://boards-api.greenhouse.io/v1/boards/stone/jobs?content=true",
                "https://boards-api.greenhouse.io/v1/boards/saiu-do-greenhouse/jobs?content=true");
    }

    @Test
    void greenhouseSemNenhumaEmpresaRespondendoAvisaOErro(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve(GreenhouseFonte.ARQUIVO), "a\nb\n");
        var fonte = new GreenhouseFonte(home.toString(), (uri, empresa) -> {
            throw new IOException("HTTP 404");
        });
        assertThatThrownBy(fonte::buscar).hasMessageContaining("Nenhuma empresa do Greenhouse respondeu: a, b");
    }

    static final String LEVER = """
            [
             {"text":"Desenvolvedor Júnior | Java","hostedUrl":"https://jobs.lever.co/ciandt/1","country":"BR",
              "workplaceType":"remote","categories":{"location":"Brazil"},"createdAt":1795637840022,
              "descriptionPlain":"Na CI&T você vai programar.",
              "lists":[{"text":"Requisitos","content":"<li>Java</li><li>Spring Boot</li>"}],
              "additionalPlain":"Benefícios: plano de saúde"},
             {"text":"Estágio Dev","hostedUrl":"https://jobs.lever.co/ciandt/2","country":"BR",
              "workplaceType":"hybrid","categories":{"location":"Florianópolis"},"createdAt":1795637840022,
              "descriptionPlain":"Estágio","lists":[]},
             {"text":"Junior Developer","hostedUrl":"https://jobs.lever.co/ciandt/3","country":"GB",
              "workplaceType":"hybrid","categories":{"location":"London"},"descriptionPlain":"x","lists":[]}
            ]""";

    @Test
    void leverSoFicaComVagasDoBrasilEJuntaAsListasNaDescricao() {
        List<Vaga> vagas = LeverFonte.converter(LEVER, "CI&T");

        assertThat(vagas).extracting(Vaga::titulo).containsExactly("Desenvolvedor Júnior | Java", "Estágio Dev");
        Vaga remota = vagas.get(0);
        assertThat(remota.fonte()).isEqualTo("lever");
        assertThat(remota.empresa()).isEqualTo("CI&T");
        assertThat(remota.modelo()).isEqualTo("remoto");
        assertThat(remota.cidade()).isEmpty();
        assertThat(remota.descricao()).contains("Na CI&T", "Requisitos\n- Java\n- Spring Boot", "plano de saúde");
        assertThat(remota.publicadaEm()).isNotNull();
        assertThat(vagas.get(1).modelo()).isEqualTo("hibrido");
        assertThat(vagas.get(1).cidade()).isEqualTo("Florianópolis");
    }

    @Test
    void leverSemNomeNoArquivoUsaOCodigo(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve(LeverFonte.ARQUIVO), "conta-azul\n");
        var fonte = new LeverFonte(home.toString(), (uri, empresa) -> {
            assertThat(uri.toString()).isEqualTo("https://api.lever.co/v0/postings/conta-azul?mode=json");
            return LEVER;
        });
        assertThat(fonte.buscar()).extracting(Vaga::empresa).containsOnly("Conta Azul");
    }

    static final String TRAMPOS_LISTA = """
            {"opportunities":[
              {"id":1,"name":"Desenvolvedor(a) Júnior","category_slug":"ti","city":"São Paulo","state":"SP",
               "home_office":true,"hybrid":false,"company":{"name":"Agência X"}},
              {"id":2,"name":"Desenvolvedor Sênior","category_slug":"ti","home_office":true,"company":{"name":"Y"}},
              {"id":3,"name":"Analista de Mídia Jr","category_slug":"midia","home_office":true,"company":{"name":"Z"}}
            ],"pagination":{"total":3,"total_pages":1,"per_page":12}}""";

    static final String TRAMPOS_DETALHE = """
            {"opportunity":{"id":"1","name":"Desenvolvedor(a) Júnior","category_slug":"ti","city":"São Paulo",
             "state":"SP","home_office":true,"hybrid":false,"published_at":"2026-11-22T11:50:06.000-03:00",
             "salary":"R$ 3.500,00","regime":"CLT","description":"Vaga para dev.\\r\\nVenha!",
             "prerequisite":"React e Node","desirable":"TypeScript","other_info":"Remoto de qualquer lugar do Brasil",
             "custom_company_name":null,"company":{"name":"Agência X"}}}""";

    @Test
    void tramposSoBuscaODetalheDasVagasDeTiQueOTituloNaoDescarta() throws Exception {
        List<String> pedidos = new ArrayList<>();
        var fonte = new TramposFonte(new FiltroVagas(), (uri, x) -> {
            pedidos.add(uri.toString());
            return uri.getPath().endsWith("/opportunities") ? TRAMPOS_LISTA : TRAMPOS_DETALHE;
        });

        List<Vaga> vagas = fonte.buscar();

        assertThat(pedidos).containsExactly("https://trampos.co/api/v2/opportunities?page=1",
                "https://trampos.co/api/v2/opportunities/1");
        assertThat(vagas).hasSize(1);
        Vaga v = vagas.get(0);
        assertThat(v.fonte()).isEqualTo("trampos");
        assertThat(v.url()).isEqualTo("https://trampos.co/oportunidades/1");
        assertThat(v.modelo()).isEqualTo("remoto");
        assertThat(v.empresa()).isEqualTo("Agência X");
        assertThat(v.descricao()).contains("Vaga para dev.\nVenha!", "Requisitos:\nReact e Node",
                "Diferenciais:\nTypeScript", "Regime: CLT", "Salário: R$ 3.500,00").doesNotContain("\r");
        assertThat(v.publicadaEm()).isNotNull();
    }
}
