package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** HTML no formato do site (encurtado): lista com data-location e página da vaga com JSON-LD (schema.org). */
class EnliztFonteTest {

    static String item(String slug, String titulo, String local) {
        return """
                <li data-location="%s"><a href="https://acme.enlizt.me/vagas/%s" data-title="%s">
                <div class="title-container"><div class="title-text">%s</div></div></a></li>
                """.formatted(local, slug, titulo, titulo);
    }

    static final String LISTA = "<html><head><title>Acme Tech - Vagas Abertas | Powered by Plooral</title></head><body>"
            + "<h2>Tecnologia</h2><ul>"
            + item("dev-java-junior-1", "Desenvolvedor(a) Java Júnior", "Florianópolis, SC")
            + item("dev-python-senior-2", "Desenvolvedor(a) Python Sênior", "Florianópolis, SC")
            + item("analista-comercial-3", "Analista Comercial", "Florianópolis, SC")
            + item("dev-php-junior-4", "Desenvolvedor(a) PHP Júnior", "São Paulo, SP")
            + "</ul></body></html>";

    static String detalhe(String titulo, String descricao, String data) {
        return """
                <html><head><script type="application/ld+json">
                {"@context":"http://schema.org","@type":"JobPosting","title":"%s",
                 "description":"%s","datePosted":"%s","employmentType":"FULL_TIME",
                 "hiringOrganization":{"@type":"Organization","name":"Acme Tech"},
                 "jobLocation":{"@type":"Place","address":{"@type":"PostalAddress",
                   "addressLocality":"Florianópolis","addressRegion":"SC","addressCountry":"BRA"}}}
                </script></head><body></body></html>""".formatted(titulo, descricao, data);
    }

    static final String DETALHE_JAVA = detalhe("Desenvolvedor(a) Java Júnior",
            "<p><strong>Desenvolvedor(a) Java Júnior</strong> Florianópolis/SC · Presencial (Estreito) · CLT</p>"
                    + "<p>Requisitos:</p><ul><li>Java</li><li>Spring Boot</li></ul>",
            "2026-11-25T15:04:54.199Z");

    @Test
    void leOsItensDaListaComTituloLocalELink() {
        List<EnliztFonte.Cartao> c = EnliztFonte.cartoes(LISTA);

        assertThat(c).hasSize(4);
        assertThat(c.get(0)).isEqualTo(new EnliztFonte.Cartao("https://acme.enlizt.me/vagas/dev-java-junior-1",
                "Desenvolvedor(a) Java Júnior", "Florianópolis, SC"));
        assertThat(EnliztFonte.nomeDaEmpresa(LISTA)).isEqualTo("Acme Tech");
    }

    @Test
    void converteAPaginaDaVagaPeloJsonLd() {
        EnliztFonte.Cartao c = EnliztFonte.cartoes(LISTA).get(0);

        Vaga v = EnliztFonte.converter(c, DETALHE_JAVA, "Acme Tech");

        assertThat(v.fonte()).isEqualTo("enlizt");
        assertThat(v.titulo()).isEqualTo("Desenvolvedor(a) Java Júnior");
        assertThat(v.empresa()).isEqualTo("Acme Tech");
        assertThat(v.cidade()).isEqualTo("Florianópolis");
        assertThat(v.uf()).isEqualTo("SC");
        assertThat(v.modelo()).isEqualTo("presencial");
        assertThat(v.url()).isEqualTo("https://acme.enlizt.me/vagas/dev-java-junior-1");
        assertThat(v.descricao()).contains("Requisitos").contains("Spring Boot").doesNotContain("<li>");
        assertThat(v.publicadaEm()).isNotNull();
    }

    @Test
    void oModeloDeTrabalhoVemDoTextoDaVaga() {
        EnliztFonte.Cartao c = EnliztFonte.cartoes(LISTA).get(0);

        Vaga remoto = EnliztFonte.converter(c, detalhe("Dev", "<p>Dev Java · Remoto · CLT</p>", "2026-11-25"), "Acme");
        Vaga hibrido = EnliztFonte.converter(c, detalhe("Dev", "<p>Dev Java · Híbrido (2x) · CLT</p>", "2026-11-25"),
                "Acme");

        assertThat(remoto.modelo()).isEqualTo("remoto");
        assertThat(hibrido.modelo()).isEqualTo("hibrido");
    }

    @Test
    void soAbreAPaginaDeQuemPassaNoFiltroEQueAindaNaoConhece(@TempDir Path home) throws Exception {
        List<String> pedidos = new ArrayList<>();
        Files.writeString(home.resolve("empresas-enlizt.txt"), "acme Acme Tech\n");
        var fonte = new EnliztFonte(home.toString(), new FiltroVagas(), id -> false, uri -> {
            pedidos.add(uri.toString());
            return uri.getPath().equals("/vagas") ? LISTA : DETALHE_JAVA;
        }, 0);

        List<Vaga> vagas = fonte.buscar();

        // sênior, outra área e fora da região são descartados pelo anúncio, sem abrir a página
        assertThat(vagas).extracting(Vaga::titulo).containsExactly("Desenvolvedor(a) Java Júnior");
        assertThat(pedidos).containsExactly("https://acme.enlizt.me/vagas",
                "https://acme.enlizt.me/vagas/dev-java-junior-1");
    }

    @Test
    void vagaQueORadarJaConheceNaoAbreDeNovo(@TempDir Path home) throws Exception {
        List<String> pedidos = new ArrayList<>();
        Files.writeString(home.resolve("empresas-enlizt.txt"), "acme\n");
        var fonte = new EnliztFonte(home.toString(), new FiltroVagas(), id -> true, uri -> {
            pedidos.add(uri.toString());
            return LISTA;
        }, 0);

        assertThat(fonte.buscar()).isEmpty();
        assertThat(pedidos).containsExactly("https://acme.enlizt.me/vagas");
    }

    @Test
    void umaEmpresaComErroNaoDerrubaAsOutras(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve("empresas-enlizt.txt"), "quebrada\nacme Acme Tech\n");
        var fonte = new EnliztFonte(home.toString(), new FiltroVagas(), id -> false, uri -> {
            if (uri.getHost().startsWith("quebrada")) {
                throw new java.io.IOException("HTTP 404");
            }
            return uri.getPath().equals("/vagas") ? LISTA : DETALHE_JAVA;
        }, 0);

        assertThat(fonte.buscar()).extracting(Vaga::titulo).containsExactly("Desenvolvedor(a) Java Júnior");
    }

    @Test
    void listaDeEmpresasAceitaCodigoELinkDaPagina() {
        Map<String, String> m = ListaEmpresas.ler("""
                # comentário
                tributodevido
                https://fluidapi.enlizt.me/vagas Fluid
                """, EnliztFonte.LINK);

        assertThat(m).containsEntry("tributodevido", "").containsEntry("fluidapi", "Fluid");
    }

    /** O agregador da ACATE (enlizt.me/aggregator/acate/positions) lista as vagas de várias empresas de uma vez. */
    static String cartaoAcate(String empresa, String slug, String titulo, String local) {
        return """
                <div class="position-card"><div class="position-info">
                <a class="company-name" href="https://%s.enlizt.me/vagas/%s" target="_blank">%s</a>
                <p class="position-name">%s</h3>
                <p class="position-location">%s</p>
                <a class="position-link" href="https://%s.enlizt.me/vagas/%s" target="_blank">Saiba Mais</a>
                </div></div>
                """.formatted(empresa.toLowerCase(), slug, empresa, titulo, local, empresa.toLowerCase(), slug);
    }

    static final String AGREGADOR = "<html><head><title>Plooral + Acate</title></head><body><div class=\"positions-result\">"
            + cartaoAcate("Norus", "estagio_infra-1", "Estágio em Infraestrutura e redes", "Florianópolis, SC")
            + cartaoAcate("Norus", "estagio_marketing-2", "Estágio em Marketing", "Florianópolis, SC")
            + cartaoAcate("CERTI", "dev_pleno-3", "Gerente de Sistemas de Potência", "Florianópolis, SC")
            + "</div></body></html>";
    static final String SEM_CARTOES = "<html><body><div class=\"positions-result\"></div></body></html>";

    @Test
    void leOsCartoesDoAgregadorDaAcate() {
        List<EnliztFonte.Cartao> c = EnliztFonte.cartoesAgregador(AGREGADOR);

        assertThat(c).hasSize(3);
        assertThat(c.get(0)).isEqualTo(new EnliztFonte.Cartao("https://norus.enlizt.me/vagas/estagio_infra-1",
                "Estágio em Infraestrutura e redes", "Florianópolis, SC", "Norus"));
        assertThat(EnliztFonte.cartoesAgregador(SEM_CARTOES)).isEmpty();
    }

    @Test
    void buscaNoAgregadorDaAcateEParaNaPaginaVazia(@TempDir Path home) throws Exception {
        List<String> pedidos = new ArrayList<>();
        Files.writeString(home.resolve("empresas-enlizt.txt"), "# nenhuma empresa avulsa\n");
        var fonte = new EnliztFonte(home.toString(), new FiltroVagas(), id -> false, uri -> {
            pedidos.add(uri.toString());
            if (uri.getPath().equals("/aggregator/acate/positions")) {
                return uri.getQuery().contains("page=1") ? AGREGADOR : SEM_CARTOES;
            }
            return detalhe("Estágio em Infraestrutura e redes", "<p>Estágio · Presencial · Florianópolis</p>",
                    "2026-11-30T10:00:00.000Z");
        }, 0, true);

        List<Vaga> vagas = fonte.buscar();

        // marketing e "gerente" são descartados pelo anúncio, sem abrir a página
        assertThat(vagas).singleElement().satisfies(v -> {
            assertThat(v.titulo()).isEqualTo("Estágio em Infraestrutura e redes");
            assertThat(v.fonte()).isEqualTo("enlizt");
        });
        assertThat(pedidos).hasSize(3)
                .anyMatch(p -> p.contains("/aggregator/acate/positions") && p.contains("page=1"))
                .anyMatch(p -> p.contains("page=2"))
                .anyMatch(p -> p.equals("https://norus.enlizt.me/vagas/estagio_infra-1"));
    }

    @Test
    void mesmaVagaNaListaDaEmpresaENoAgregadorAbreUmaVezSo(@TempDir Path home) throws Exception {
        List<String> pedidos = new ArrayList<>();
        Files.writeString(home.resolve("empresas-enlizt.txt"), "norus Norus\n");
        String listaNorus = "<html><head><title>Norus - Vagas Abertas | Powered by Plooral</title></head><body><ul>"
                + "<li data-location=\"Florianópolis, SC\"><a href=\"https://norus.enlizt.me/vagas/estagio_infra-1\""
                + " data-title=\"Estágio em Infraestrutura e redes\">x</a></li></ul></body></html>";
        var fonte = new EnliztFonte(home.toString(), new FiltroVagas(), id -> false, uri -> {
            pedidos.add(uri.toString());
            if (uri.getPath().equals("/aggregator/acate/positions")) {
                return uri.getQuery().contains("page=1") ? AGREGADOR : SEM_CARTOES;
            }
            return uri.getPath().equals("/vagas") ? listaNorus
                    : detalhe("Estágio em Infraestrutura e redes", "<p>Estágio · Presencial</p>", "2026-11-30T10:00:00.000Z");
        }, 0, true);

        assertThat(fonte.buscar()).hasSize(1);
        assertThat(pedidos.stream().filter(p -> p.endsWith("/vagas/estagio_infra-1"))).hasSize(1);
    }

    @Test
    void agregadorForaDoArNaoDerrubaAsEmpresasDaLista(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve("empresas-enlizt.txt"), "acme Acme Tech\n");
        var fonte = new EnliztFonte(home.toString(), new FiltroVagas(), id -> false, uri -> {
            if (uri.getPath().equals("/aggregator/acate/positions")) {
                throw new java.io.IOException("HTTP 500");
            }
            return uri.getPath().equals("/vagas") ? LISTA : DETALHE_JAVA;
        }, 0, true);

        assertThat(fonte.buscar()).extracting(Vaga::titulo).containsExactly("Desenvolvedor(a) Java Júnior");
    }
}
