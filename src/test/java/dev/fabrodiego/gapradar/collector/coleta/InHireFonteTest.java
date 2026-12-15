package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InHireFonteTest {

    static String arquivo(String nome) throws IOException {
        return Files.readString(Path.of("src/test/resources/" + nome));
    }

    @Test
    void listaDeEmpresasAceitaNomeOuLinkEIgnoraComentarios() {
        String texto = """
                # empresas que usam InHire
                db1
                https://capef.inhire.app/vagas
                Spark.inhire.app   # comentário no fim
                db1
                nome com espaço
                """;
        assertThat(InHireFonte.empresas(texto)).containsExactly("db1", "capef", "spark");
    }

    @Test
    void empresaComPaginaDeVagasSeparada() {
        String texto = """
                cielo/tecnologia
                https://magazineluiza.inhire.app/luizalabs/vagas
                https://sidia.inhire.app/sidia/vagas/2d40cbbd-5189/desenvolvedor-jr
                https://db1.inhire.app/vagas/4edc9a91/desenvolvedor
                """;
        assertThat(InHireFonte.empresas(texto))
                .containsExactly("cielo/tecnologia", "magazineluiza/luizalabs", "sidia/sidia", "db1");
        assertThat(InHireFonte.tenant("cielo/tecnologia")).isEqualTo("cielo");
        assertThat(InHireFonte.url("cielo/tecnologia", "abc")).isEqualTo("https://cielo.inhire.app/tecnologia/vagas/abc");
        assertThat(InHireFonte.url("db1", "abc")).isEqualTo("https://db1.inhire.app/vagas/abc");
        assertThat(InHireFonte.slug("AI Software Engineering | Senior")).isEqualTo("ai-software-engineering-or-senior");
        assertThat(InHireFonte.slug("Desenvolvedor(a) Mobile Pleno - React Native ✨"))
                .isEqualTo("desenvolvedor-a-mobile-pleno-react-native");
    }

    @Test
    void paginaSeparadaUsaOEnderecoDaPagina(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve("empresas-inhire.txt"), "db1/tecnologia\n");
        List<String> pedidos = java.util.Collections.synchronizedList(new ArrayList<>());
        String lista = arquivo("inhire-lista.json");
        String vaga = arquivo("inhire-vaga.json");
        var fonte = new InHireFonte(home.toString(), new FiltroVagas(), (uri, empresa) -> {
            pedidos.add(uri.getPath());
            return uri.getPath().endsWith("/careerPage/tecnologia") ? lista : vaga;
        });

        List<Vaga> vagas = fonte.buscar();

        assertThat(pedidos.get(0)).isEqualTo("/job-posts/public/pages/careerPage/tecnologia");
        assertThat(vagas.get(0).url()).startsWith("https://db1.inhire.app/tecnologia/vagas/").endsWith("-java-and-angular");
    }

    @Test
    void soBuscaODetalheDasVagasQuePodemServir() throws Exception {
        List<InHireFonte.Anuncio> anuncios = InHireFonte.anuncios(arquivo("inhire-lista.json"), "db1");
        assertThat(anuncios).hasSize(7);

        var filtro = new FiltroVagas();
        assertThat(anuncios.stream().filter(a -> a.brasil() && !filtro.descartaPeloAnuncio(a.comoVaga())).map(InHireFonte.Anuncio::jobId))
                // fica: júnior remoto, estágio em Floripa, QA remoto sem nível no título (a área se decide pela
                // descrição). Pleno também passa. Sai: estágio em Maringá e "Analista Comercial Júnior" (título de outra área).
                .containsExactly("4edc9a91-76a5-4278-b8da-3fe6ea5ac258", "b1", "b5", "b6");
        assertThat(anuncios.get(3).brasil()).isFalse(); // a vaga do México nem é considerada

        InHireFonte.Anuncio floripa = anuncios.get(5);
        assertThat(floripa.cidade()).isEqualTo("Florianópolis");
        assertThat(floripa.uf()).isEqualTo("SC");
        assertThat(floripa.modelo()).isEqualTo("hibrido");
    }

    @Test
    void converteODetalheDaVaga() throws Exception {
        Vaga v = InHireFonte.converter(arquivo("inhire-vaga.json"), "db1");

        assertThat(v.fonte()).isEqualTo("inhire");
        assertThat(v.titulo()).isEqualTo("Desenvolvedor Fullstack Júnior - Java & Angular");
        assertThat(v.empresa()).isEqualTo("DB1 Group");
        assertThat(v.modelo()).isEqualTo("remoto");
        // sem o nome da vaga no fim, a página do InHire mostra 404
        assertThat(v.url()).isEqualTo("https://db1.inhire.app/vagas/4edc9a91-76a5-4278-b8da-3fe6ea5ac258"
                + "/desenvolvedor-fullstack-junior-java-and-angular");
        // o id não muda com o nome: as vagas já salvas continuam as mesmas
        assertThat(v.id()).isEqualTo(Vaga.idPara("inhire", "https://db1.inhire.app/vagas/4edc9a91-76a5-4278-b8da-3fe6ea5ac258"));
        assertThat(v.descricao()).contains("cada linha de código").contains("Spring Boot").doesNotContain("&oacute;");
        // republicada depois: vale a data mais nova
        assertThat(v.publicadaEm()).isEqualTo(Instant.parse("2026-11-27T20:06:32.613Z"));
    }

    @Test
    void empresaQueSaiuDoInHireNaoAtrapalhaAsOutras(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve("empresas-inhire.txt"), "sumiu\ndb1\n");
        List<String> pedidos = java.util.Collections.synchronizedList(new ArrayList<>());
        String lista = arquivo("inhire-lista.json");
        String vaga = arquivo("inhire-vaga.json");
        var fonte = new InHireFonte(home.toString(), new FiltroVagas(), (uri, empresa) -> {
            pedidos.add(empresa + " " + uri.getPath());
            if (empresa.equals("sumiu")) {
                throw new IOException("InHire respondeu HTTP 404");
            }
            return uri.getPath().endsWith("/pages") ? lista : vaga;
        });

        List<Vaga> vagas = fonte.buscar();

        assertThat(vagas).hasSize(1); // o detalhe de teste é sempre a mesma vaga
        assertThat(pedidos).hasSize(1 + 1 + 4); // sumiu + lista da db1 + 4 detalhes
    }

    @Test
    void todasAsEmpresasComErroViraErroDaFonte(@TempDir Path home) throws Exception {
        Files.writeString(home.resolve("empresas-inhire.txt"), "sumiu\n");
        var fonte = new InHireFonte(home.toString(), new FiltroVagas(), (uri, empresa) -> {
            throw new IOException("InHire respondeu HTTP 404");
        });
        assertThatThrownBy(fonte::buscar).hasMessageContaining("sumiu");
    }

    @Test
    void semArquivoUsaADb1(@TempDir Path home) {
        var fonte = new InHireFonte(home.toString(), new FiltroVagas(), (uri, empresa) -> "{}");
        assertThat(fonte.empresas()).containsExactly("db1");
    }
}
