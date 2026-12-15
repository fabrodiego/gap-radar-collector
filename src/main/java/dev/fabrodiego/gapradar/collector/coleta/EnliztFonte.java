package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import dev.fabrodiego.gapradar.collector.vaga.VagaRepository;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Enlizt (Plooral): sistema de vagas usado por empresas de tecnologia de Florianópolis (ACATE). Cada empresa tem a
 * própria página (empresa.enlizt.me/vagas); o Radar lê as empresas de empresas-enlizt.txt. A lista traz título e local;
 * a página de cada vaga traz a descrição e a data em dados estruturados (JSON-LD, schema.org JobPosting).
 * Como no InHire, o Radar descarta pelo título e local o que não serve antes de abrir a página da vaga.
 */
@Component
public class EnliztFonte implements FonteVagas {

    static final String ARQUIVO = "empresas-enlizt.txt";
    static final Pattern LINK = Pattern.compile("([a-z0-9][a-z0-9-]*)\\.enlizt\\.me");
    /** Vagas das empresas associadas à ACATE (Florianópolis) que usam o Enlizt, numa lista só. */
    static final String AGREGADOR = "https://www.enlizt.me/aggregator/acate/positions"
            + "?category=undefined&company=undefined&location=undefined&page=";
    static final int MAX_PAGINAS_ACATE = 6;
    static final Map<String, String> PADRAO = GreenhouseFonte.padrao("tributodevido", "fluidapi", "enliztvagas");
    private static final Pattern NOME_NO_TITULO = Pattern.compile("^(.*?)\\s+-\\s+Vagas Abertas", Pattern.CASE_INSENSITIVE);

    @FunctionalInterface
    interface Http {
        String get(URI uri) throws IOException, InterruptedException;
    }

    /** Um item da lista de vagas, antes de abrir a página da vaga. {@code empresa} só vem no agregador da ACATE. */
    record Cartao(String url, String titulo, String local, String empresa) {
        Cartao(String url, String titulo, String local) {
            this(url, titulo, local, "");
        }

        Vaga comoVaga(String empresaPadrao) {
            LocalEscrito l = LocalEscrito.de(local);
            return Vaga.nova("enlizt", titulo, empresa.isEmpty() ? empresaPadrao : empresa, l.cidade(), l.uf(),
                    l.modelo(), url, "", null);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(EnliztFonte.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path arquivo;
    private final FiltroVagas filtro;
    private final Predicate<String> jaConhecida;
    private final Http http;
    private final long pausaMs;
    private final boolean agregadorAcate;

    @Autowired
    public EnliztFonte(@Value("${radar.home:.}") String home, FiltroVagas filtro, VagaRepository repo) {
        this(home, filtro, id -> repo.buscar(id).isPresent(), comHttpJson(), 300, true);
    }

    EnliztFonte(String home, FiltroVagas filtro, Predicate<String> jaConhecida, Http http, long pausaMs) {
        this(home, filtro, jaConhecida, http, pausaMs, false);
    }

    EnliztFonte(String home, FiltroVagas filtro, Predicate<String> jaConhecida, Http http, long pausaMs,
            boolean agregadorAcate) {
        this.arquivo = Path.of(home, ARQUIVO);
        this.filtro = filtro;
        this.jaConhecida = jaConhecida;
        this.http = http;
        this.pausaMs = pausaMs;
        this.agregadorAcate = agregadorAcate;
    }

    private static Http comHttpJson() {
        HttpJson h = new HttpJson();
        return uri -> h.get(uri, "Enlizt (" + uri.getHost() + ")", Map.of("Accept", "text/html"));
    }

    @Override
    public String nome() {
        return "enlizt";
    }

    /** As empresas do arquivo e, junto, o agregador da ACATE. Uma falha de um lado não derruba o outro. */
    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        Map<String, Vaga> porId = new LinkedHashMap<>();
        Set<String> vistas = new HashSet<>();
        IOException falhaDasEmpresas = null;
        try {
            GreenhouseFonte.buscarTodas(ListaEmpresas.ler(arquivo, PADRAO, LINK), "Enlizt",
                    (codigo, nome) -> daEmpresa(codigo, nome, vistas)).forEach(v -> porId.putIfAbsent(v.id(), v));
        } catch (IOException e) {
            falhaDasEmpresas = e;
        }
        if (agregadorAcate) {
            try {
                abrir(cartoesDoAgregador(), "", vistas).forEach(v -> porId.putIfAbsent(v.id(), v));
            } catch (IOException e) {
                log.warn("Enlizt: o agregador da ACATE falhou: {}", e.getMessage());
                if (falhaDasEmpresas != null) {
                    throw falhaDasEmpresas;
                }
            }
        } else if (falhaDasEmpresas != null) {
            throw falhaDasEmpresas;
        }
        return new ArrayList<>(porId.values());
    }

    private List<Vaga> daEmpresa(String codigo, String nomeNoArquivo, Set<String> vistas)
            throws IOException, InterruptedException {
        String lista = http.get(URI.create("https://" + codigo + ".enlizt.me/vagas"));
        String empresa = nomeNoArquivo.isEmpty() ? nomeDaEmpresa(lista) : nomeNoArquivo;
        return abrir(cartoes(lista), empresa, vistas);
    }

    /** O agregador tem poucas páginas: para na primeira vazia, ou no máximo de páginas. */
    private List<Cartao> cartoesDoAgregador() throws IOException, InterruptedException {
        Map<String, Cartao> porUrl = new LinkedHashMap<>();
        for (int p = 1; p <= MAX_PAGINAS_ACATE; p++) {
            List<Cartao> pagina = cartoesAgregador(http.get(URI.create(AGREGADOR + p)));
            if (pagina.isEmpty()) {
                break;
            }
            pagina.forEach(c -> porUrl.putIfAbsent(c.url(), c));
            Thread.sleep(pausaMs);
        }
        return new ArrayList<>(porUrl.values());
    }

    /** Só abre a página de quem passa no filtro, ainda não é conhecido e não foi visto nesta busca. */
    private List<Vaga> abrir(List<Cartao> cartoes, String empresaPadrao, Set<String> vistas)
            throws InterruptedException {
        List<Vaga> out = new ArrayList<>();
        for (Cartao c : cartoes) {
            if (!vistas.add(c.url())) {
                continue;
            }
            Vaga anuncio = c.comoVaga(empresaPadrao);
            if (filtro.descartaPeloAnuncio(anuncio) || jaConhecida.test(anuncio.id())) {
                continue;
            }
            Thread.sleep(pausaMs);
            try {
                Vaga v = converter(c, http.get(URI.create(c.url())), anuncio.empresa());
                if (v != null) {
                    out.add(v);
                }
            } catch (IOException e) {
                log.warn("Enlizt: não abri {}: {}", c.url(), e.getMessage());
            }
        }
        return out;
    }

    /** Os cartões do agregador: empresa, cargo, cidade e o link da vaga na página da empresa. */
    static List<Cartao> cartoesAgregador(String html) {
        Map<String, Cartao> porUrl = new LinkedHashMap<>();
        for (Element card : Jsoup.parse(html).select("div.position-card")) {
            Element a = card.selectFirst("a.company-name[href]");
            Element titulo = card.selectFirst("p.position-name");
            Element local = card.selectFirst("p.position-location");
            if (a == null || titulo == null || titulo.text().isBlank()) {
                continue;
            }
            String url = a.attr("href").strip();
            if (url.startsWith("http") && url.contains("/vagas/")) {
                porUrl.putIfAbsent(url, new Cartao(url, titulo.text().strip(), local == null ? "" : local.text().strip(),
                        a.text().strip()));
            }
        }
        return new ArrayList<>(porUrl.values());
    }

    static List<Cartao> cartoes(String html) {
        Map<String, Cartao> porUrl = new LinkedHashMap<>();
        for (Element a : Jsoup.parse(html).select("li[data-location] > a[href]")) {
            String url = a.attr("href").strip();
            String titulo = a.hasAttr("data-title") ? a.attr("data-title").strip() : a.text().strip();
            if (url.startsWith("http") && url.contains("/vagas/") && !titulo.isEmpty()) {
                porUrl.putIfAbsent(url, new Cartao(url, titulo, a.parent().attr("data-location").strip()));
            }
        }
        return new ArrayList<>(porUrl.values());
    }

    /** O título da página é "Empresa - Vagas Abertas | Powered by Plooral". */
    static String nomeDaEmpresa(String html) {
        var m = NOME_NO_TITULO.matcher(Jsoup.parse(html).title().strip());
        return m.find() ? m.group(1).strip() : "";
    }

    /** null quando a página não traz os dados da vaga. */
    static Vaga converter(Cartao c, String html, String empresaPadrao) {
        JsonNode vaga = jobPosting(Jsoup.parse(html));
        if (vaga == null) {
            return null;
        }
        String descricao = Textos.htmlParaTexto(texto(vaga, "description"));
        String org = texto(vaga.path("hiringOrganization"), "name");
        String empresa = org.isEmpty() ? empresaPadrao : org;
        String titulo = texto(vaga, "title").isEmpty() ? c.titulo() : texto(vaga, "title");

        // o JSON-LD não diz se é remoto: isso vem escrito no começo da descrição ("Presencial", "Híbrido", "Remoto")
        LocalEscrito daLista = LocalEscrito.de(c.local());
        String inicio = Textos.normalizar(descricao.substring(0, Math.min(descricao.length(), 600)));
        String modelo = "TELECOMMUTE".equals(texto(vaga, "jobLocationType")) || inicio.contains("remoto")
                || inicio.contains("home office") ? "remoto" : inicio.contains("hibrido") ? "hibrido"
                        : daLista.modelo();
        JsonNode endereco = vaga.path("jobLocation").path("address");
        String cidade = texto(endereco, "addressLocality").isEmpty() ? daLista.cidade()
                : texto(endereco, "addressLocality");
        String uf = texto(endereco, "addressRegion").isEmpty() ? daLista.uf() : texto(endereco, "addressRegion");
        if (modelo.equals("remoto")) {
            cidade = "";
            uf = "";
        }
        Instant publicada = GreenhouseFonte.data(texto(vaga, "datePosted"));
        return Vaga.nova("enlizt", titulo, empresa, cidade, uf, modelo, c.url(), descricao, publicada);
    }

    private static JsonNode jobPosting(Document doc) {
        for (Element s : doc.select("script[type=application/ld+json]")) {
            try {
                JsonNode n = JSON.readTree(s.data());
                for (JsonNode item : n.isArray() ? n : List.of(n)) {
                    if ("JobPosting".equals(texto(item, "@type"))) {
                        return item;
                    }
                }
            } catch (RuntimeException e) {
                log.debug("Enlizt: JSON-LD ilegível: {}", e.getMessage());
            }
        }
        return null;
    }

    private static String texto(JsonNode j, String campo) {
        return GreenhouseFonte.texto(j, campo);
    }
}
