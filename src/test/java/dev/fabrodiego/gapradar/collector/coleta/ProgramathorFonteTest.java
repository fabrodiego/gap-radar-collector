package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** HTML no formato do site (encurtado), com os ícones que marcam empresa, local, nível e contrato. */
class ProgramathorFonteTest {

    static String cartao(int id, String titulo, String local, String nivel) {
        return """
                <div class="cell-list "><a href="/jobs/%d-vaga"><div class="row"><div class="col-sm-9">
                <div class="cell-list-content"><h3 class="text-24">%s</h3><div class='cell-list-content-icon'>
                <span><i class='fa fa-briefcase'></i>Empresa %d</span>
                <span><i class='fas fa-map-marker-alt'></i>%s</span>
                <span><i class='far fa-chart-bar'></i>%s</span>
                <span><i class='far fa-file-alt'></i>CLT</span></div></div></div></div></a></div>
                """.formatted(id, titulo, id, local, nivel);
    }

    static final String LISTA = "<html><body><div class='col-md-9'>"
            + cartao(1, "Desenvolvedor Java Júnior", "Remoto", "Júnior")
            + cartao(2, "Desenvolvedor Python Sênior", "Remoto", "Sênior")
            + cartao(3, "Estágio em Desenvolvimento", "Florianópolis", "Júnior")
            + cartao(4, "Desenvolvedor PHP Júnior", "São Paulo", "Júnior")
            + "</div></body></html>";

    static final String DETALHE = """
            <html><body><h1>Desenvolvedor Java Júnior</h1>
            <p>Publicada em <time datetime="2026-11-25">25/11/2026</time></p>
            <a href="/jobs-java"><span class="tag">Java</span></a><a href="/jobs-spring"><span class="tag">Spring</span></a>
            <div class="row"><p><span class="icon-offer"><i class="fas fa-map-marker-alt"></i></span><a> Home Office (Remoto)</a></p></div>
            <div class="row"><p><span class="icon-offer"><i class="far fa-money-bill-alt"></i></span> Salário: Até R$ 4.000</p></div>
            <div class="line-height-2-4"><h3>Descrição da vaga</h3><p>Vaga para dev júnior.</p>
            <ul><li>Java</li><li>SQL</li></ul></div></body></html>""";

    @Test
    void leCartoesDaLista() {
        List<ProgramathorFonte.Cartao> c = ProgramathorFonte.cartoes(LISTA);
        assertThat(c).hasSize(4);
        assertThat(c.get(0)).isEqualTo(new ProgramathorFonte.Cartao("https://programathor.com.br/jobs/1-vaga",
                "Desenvolvedor Java Júnior", "Empresa 1", "Remoto", "Júnior", "CLT"));
    }

    @Test
    void seloDePresencialNaoEntraNoTitulo() {
        String html = cartao(9, "<span class=\"presential-only-badge\">📍 PRESENCIAL - SOMENTE PARA CANDIDATOS NO LOCAL</span> Dev Python Júnior",
                "São Paulo  (Presencial)", "Júnior");
        assertThat(ProgramathorFonte.cartoes(html).get(0).titulo()).isEqualTo("Dev Python Júnior");
    }

    @Test
    void converteAPaginaDaVaga() {
        var c = ProgramathorFonte.cartoes(LISTA).get(0);
        Vaga v = ProgramathorFonte.converter(c, DETALHE);
        assertThat(v.fonte()).isEqualTo("programathor");
        assertThat(v.modelo()).isEqualTo("remoto");
        assertThat(v.empresa()).isEqualTo("Empresa 1");
        assertThat(v.descricao()).contains("Vaga para dev júnior.", "- Java", "Tecnologias: Java, Spring",
                "Nível: Júnior", "Contrato: CLT", "Salário: Até R$ 4.000");
        assertThat(v.publicadaEm()).isNotNull();
    }

    @Test
    void soAbreAsVagasNovasQueOTituloEOLocalNaoDescartam() throws Exception {
        List<String> pedidos = new ArrayList<>();
        String jaTem = Vaga.idPara("programathor", "https://programathor.com.br/jobs/3-vaga");
        var fonte = new ProgramathorFonte(new FiltroVagas(), jaTem::equals, uri -> {
            pedidos.add(uri.toString());
            if (uri.toString().contains("/jobs/page/")) {
                return "<html></html>";
            }
            return uri.getQuery() != null ? LISTA : DETALHE;
        }, 0);

        List<Vaga> vagas = fonte.buscar();

        // 2 é sênior, 3 já está no Radar, 4 é presencial em São Paulo: só abre a 1
        // a lista tem menos de 15 cartões: não há página 2
        assertThat(pedidos).containsExactly(ProgramathorFonte.LISTA, "https://programathor.com.br/jobs/1-vaga");
        assertThat(vagas).extracting(Vaga::titulo).containsExactly("Desenvolvedor Java Júnior");
    }

    @Test
    void quandoOSitePedeParaEsperarFicaComOQueJaLeu() throws Exception {
        String lista = "<html>" + cartao(1, "Dev Júnior", "Remoto", "Júnior") + cartao(5, "Dev Front Júnior", "Remoto",
                "Júnior") + "</html>";
        List<String> pedidos = new ArrayList<>();
        var fonte = new ProgramathorFonte(new FiltroVagas(), id -> false, uri -> {
            pedidos.add(uri.toString());
            if (uri.toString().contains("/jobs/page/") || uri.toString().endsWith("5-vaga")) {
                throw new IOException("Programathor respondeu HTTP 429");
            }
            return uri.getQuery() != null ? lista : DETALHE;
        }, 0);

        assertThat(fonte.buscar()).hasSize(1);
        assertThat(pedidos).hasSize(3);
    }

    @Test
    void bloqueioJaNaPrimeiraPaginaViraErroDaFonte() {
        var fonte = new ProgramathorFonte(new FiltroVagas(), id -> false, uri -> {
            throw new IOException("Programathor respondeu HTTP 429");
        }, 0);
        assertThatThrownBy(fonte::buscar).hasMessageContaining("HTTP 429");
    }
}
