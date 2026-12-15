package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import dev.fabrodiego.gapradar.collector.vaga.VagaRepository;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Programathor: site brasileiro só de vagas de programação. Não tem API: o Radar lê a lista de vagas júnior
 * (programathor.com.br/jobs?expertise=Júnior) e a página de cada vaga nova. O site limita os acessos (responde HTTP 429
 * "Retry later"), então o Radar vai devagar, não busca de novo a página de vaga que já conhece e, se o site pedir para
 * esperar, para e fica com o que já leu.
 */
@Component
public class ProgramathorFonte implements FonteVagas {

    static final String SITE = "https://programathor.com.br";
    static final String LISTA = SITE + "/jobs?expertise=J%C3%BAnior";
    static final int MAX_PAGINAS = 3;
    /** Páginas de vaga por coleta, no máximo: as que sobrarem ficam para a próxima. */
    static final int MAX_DETALHES = 15;
    /** Cartões numa página cheia: com menos, não há página seguinte. */
    static final int POR_PAGINA = 15;

    @FunctionalInterface
    interface Http {
        String get(URI uri) throws IOException, InterruptedException;
    }

    /** Um cartão da lista de vagas, antes de abrir a página da vaga. */
    record Cartao(String url, String titulo, String empresa, String local, String nivel, String contrato) {
        Vaga comoVaga() {
            LocalEscrito l = LocalEscrito.de(local);
            return Vaga.nova("programathor", titulo, empresa, l.cidade(), l.uf(), l.modelo(), url, "", null);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(ProgramathorFonte.class);

    private final FiltroVagas filtro;
    private final Predicate<String> jaConhecida;
    private final Http http;
    private final long pausaMs;

    @Autowired
    public ProgramathorFonte(FiltroVagas filtro, VagaRepository repo) {
        this(filtro, id -> repo.buscar(id).isPresent(), comHttpJson(), 15000);
    }

    ProgramathorFonte(FiltroVagas filtro, Predicate<String> jaConhecida, Http http, long pausaMs) {
        this.filtro = filtro;
        this.jaConhecida = jaConhecida;
        this.http = http;
        this.pausaMs = pausaMs;
    }

    private static Http comHttpJson() {
        HttpJson h = new HttpJson();
        return uri -> h.get(uri, "Programathor", Map.of("Accept", "text/html"));
    }

    @Override
    public String nome() {
        return "programathor";
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        Map<String, Cartao> cartoes = new LinkedHashMap<>();
        for (int p = 1; p <= MAX_PAGINAS; p++) {
            String url = p == 1 ? LISTA : SITE + "/jobs/page/" + p + "?expertise=J%C3%BAnior";
            List<Cartao> pagina;
            try {
                pagina = cartoes(http.get(URI.create(url)));
            } catch (IOException e) {
                if (p == 1 || !pediuParaEsperar(e)) {
                    throw e;
                }
                log.info("Programathor pediu para esperar; fica com as {} vagas já listadas", cartoes.size());
                break;
            }
            pagina.forEach(c -> cartoes.putIfAbsent(c.url(), c));
            if (pagina.size() < POR_PAGINA) {
                break;
            }
            Thread.sleep(pausaMs);
        }
        List<Vaga> out = new ArrayList<>();
        int detalhes = 0;
        for (Cartao c : cartoes.values()) {
            Vaga anuncio = c.comoVaga();
            if (filtro.descartaPeloAnuncio(anuncio) || jaConhecida.test(anuncio.id())) {
                continue;
            }
            if (detalhes++ >= MAX_DETALHES) {
                break;
            }
            Thread.sleep(pausaMs);
            try {
                out.add(converter(c, http.get(URI.create(c.url()))));
            } catch (IOException e) {
                if (!pediuParaEsperar(e)) {
                    throw e;
                }
                log.info("Programathor pediu para esperar; as outras vagas ficam para a próxima coleta");
                break;
            }
        }
        log.info("Programathor: {} vagas júnior na lista, {} abertas", cartoes.size(), out.size());
        return out;
    }

    static boolean pediuParaEsperar(IOException e) {
        return e.getMessage() != null && e.getMessage().contains("HTTP 429");
    }

    static List<Cartao> cartoes(String html) {
        Document doc = Jsoup.parse(html, SITE);
        List<Cartao> out = new ArrayList<>();
        for (Element a : doc.select("div.cell-list > a[href^=/jobs/]")) {
            Element h3 = a.selectFirst("h3");
            if (h3 == null) {
                continue;
            }
            // o selo "📍 PRESENCIAL - SOMENTE PARA CANDIDATOS NO LOCAL" fica dentro do título
            h3.select("span").remove();
            String titulo = h3.text().strip();
            if (titulo.isEmpty()) {
                continue;
            }
            out.add(new Cartao(a.absUrl("href"), titulo, icone(a, "fa-briefcase"), icone(a, "fa-map-marker-alt"),
                    icone(a, "fa-chart-bar"), icone(a, "fa-file-alt")));
        }
        return out;
    }

    /** O texto do &lt;span&gt; que tem o ícone (o site marca empresa, local, nível e contrato com ícones). */
    private static String icone(Element cartao, String classe) {
        Element i = cartao.selectFirst(".cell-list-content-icon i." + classe);
        return i == null || i.parent() == null ? "" : i.parent().text().strip();
    }

    static Vaga converter(Cartao c, String html) {
        Document doc = Jsoup.parse(html, SITE);
        Element corpo = doc.selectFirst("div.line-height-2-4");
        StringBuilder desc = new StringBuilder(corpo == null ? "" : Textos.htmlParaTexto(corpo.html()));
        List<String> tags = doc.select("span.tag").eachText();
        if (!tags.isEmpty()) {
            desc.append("\n\nTecnologias: ").append(String.join(", ", tags));
        }
        if (!c.nivel().isEmpty()) {
            desc.append("\nNível: ").append(c.nivel());
        }
        if (!c.contrato().isEmpty()) {
            desc.append("\nContrato: ").append(c.contrato());
        }
        Element salario = doc.selectFirst("i.fa-money-bill-alt");
        String textoSalario = salario == null || salario.parent() == null ? "" : salario.parent().parent().text();
        if (textoSalario.contains("R$")) {
            desc.append("\n").append(textoSalario.strip());
        }
        Vaga base = c.comoVaga();
        String modelo = base.modelo();
        Element local = doc.selectFirst("i.fa-map-marker-alt");
        String textoLocal = local == null || local.parent() == null ? "" : Textos.normalizar(local.parent().parent().text());
        if (textoLocal.contains("hibrido")) {
            modelo = "hibrido";
        } else if (textoLocal.contains("remoto") || textoLocal.contains("home office")) {
            modelo = "remoto";
        }
        Element data = doc.selectFirst("time[datetime]");
        java.time.Instant publicada = null;
        try {
            publicada = data == null ? null
                    : LocalDate.parse(data.attr("datetime")).atStartOfDay(ZoneId.of("America/Sao_Paulo")).toInstant();
        } catch (Exception e) {
            // sem data: o filtro de idade não se aplica
        }
        return Vaga.nova("programathor", c.titulo(), c.empresa(), modelo.equals("remoto") ? "" : base.cidade(),
                base.uf(), modelo, c.url(), desc.toString().strip(), publicada);
    }
}
