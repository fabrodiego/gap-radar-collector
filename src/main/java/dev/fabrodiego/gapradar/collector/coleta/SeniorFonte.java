package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import dev.fabrodiego.gapradar.collector.vaga.VagaRepository;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Portal de Talentos da Senior (portaldetalentos.senior.com.br): vagas de várias empresas, a Intelbras entre elas. A
 * página usa uma API pública (rota "anonymous", sem login) que recebe o filtro por POST. O Radar lista todas as vagas
 * das empresas de {@link #EMPRESAS} e busca alguns termos de tecnologia no portal inteiro; descarta pelo anúncio o que
 * é de outra cidade, sênior ou de outra área, e abre só a página de vaga nova, devagar e com limite por coleta.
 */
@Component
public class SeniorFonte implements FonteVagas {

    static final String API = "https://platform.senior.com.br/t/senior.com.br/bridge/1.0/anonymous/rest/hcm/"
            + "careersmanagercandidate/queries/";
    /** Empresas com todas as vagas lidas: id no portal → nome. */
    static final Map<String, String> EMPRESAS = Map.of("af20908f-a8d3-4133-9537-c6e32b13d5aa", "Intelbras");
    static final List<String> TERMOS = List.of("desenvolvedor", "programador", "software", "estágio ti");
    static final int POR_PAGINA = 50;
    static final int MAX_PAGINAS = 2;
    static final int MAX_DETALHES = 15;

    @FunctionalInterface
    interface Http {
        String post(URI uri, String json) throws IOException, InterruptedException;
    }

    private static final Logger log = LoggerFactory.getLogger(SeniorFonte.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final FiltroVagas filtro;
    private final Predicate<String> jaConhecida;
    private final Http http;
    private final long pausaMs;
    /**
     * Vagas cujo detalhe já foi aberto enquanto o collector está no ar. A que o filtro recusa não é gravada no banco;
     * sem isto ela seria aberta de novo a cada coleta e as mesmas vagas ocupariam sempre o limite de detalhes.
     */
    private final Set<String> jaAbertas = ConcurrentHashMap.newKeySet();

    @Autowired
    public SeniorFonte(FiltroVagas filtro, VagaRepository repo) {
        this(filtro, id -> repo.buscar(id).isPresent(), comHttpJson(), 3000);
    }

    SeniorFonte(FiltroVagas filtro, Predicate<String> jaConhecida, Http http, long pausaMs) {
        this.filtro = filtro;
        this.jaConhecida = jaConhecida;
        this.http = http;
        this.pausaMs = pausaMs;
    }

    private static Http comHttpJson() {
        HttpJson h = new HttpJson();
        return (uri, json) -> h.post(uri, "Portal de Talentos Senior", json);
    }

    @Override
    public String nome() {
        return "senior";
    }

    /** Uma vaga da lista, antes de abrir o detalhe. */
    record Cartao(String id, String titulo, String empresa, String tenant, String cidade, String uf, String modelo,
            Instant publicada) {
        String url() {
            String host = tenant.isEmpty() ? "www" : tenant;
            return "https://" + host + ".portaldetalentos.senior.com.br/vacancy/" + id;
        }

        Vaga comoVaga(String descricao) {
            return Vaga.nova("senior", titulo, empresa, modelo.equals("remoto") ? "" : cidade, uf, modelo, url(),
                    descricao, publicada);
        }
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        Map<String, Cartao> cartoes = new LinkedHashMap<>();
        for (String empresa : EMPRESAS.keySet()) {
            listar(corpoEmpresa(empresa), cartoes);
        }
        for (String termo : TERMOS) {
            listar(corpoTermo(termo), cartoes);
        }
        List<Vaga> out = new ArrayList<>();
        int detalhes = 0;
        for (Cartao c : cartoes.values()) {
            Vaga anuncio = c.comoVaga("");
            if (filtro.descartaPeloAnuncio(anuncio) || jaAbertas.contains(anuncio.id())
                    || jaConhecida.test(anuncio.id())) {
                continue;
            }
            if (detalhes++ >= MAX_DETALHES) {
                break;
            }
            Thread.sleep(pausaMs);
            jaAbertas.add(anuncio.id());
            out.add(c.comoVaga(descricao(http.post(URI.create(API + "findVacancyById"), corpoDetalhe(c.id())))));
        }
        log.info("Portal Senior: {} vagas listadas, {} abertas", cartoes.size(), out.size());
        return out;
    }

    private void listar(ObjectNode corpo, Map<String, Cartao> cartoes) throws IOException, InterruptedException {
        for (int p = 0; p < MAX_PAGINAS; p++) {
            corpo.put("page", p);
            JsonNode resp = JSON.readTree(http.post(URI.create(API + "searchVacancies"), corpo.toString()));
            cartoes(resp).forEach(c -> cartoes.putIfAbsent(c.id(), c));
            Thread.sleep(pausaMs);
            if (p + 1 >= resp.path("totalPages").asInt(0)) {
                break;
            }
        }
    }

    static ObjectNode corpoEmpresa(String idEmpresa) {
        ObjectNode o = JSON.createObjectNode();
        o.put("size", POR_PAGINA);
        o.putObject("match").putArray("companies").addObject().put("id", idEmpresa);
        return o;
    }

    static ObjectNode corpoTermo(String termo) {
        ObjectNode o = JSON.createObjectNode();
        o.put("size", POR_PAGINA);
        o.put("filter", termo);
        return o;
    }

    static String corpoDetalhe(String id) {
        ObjectNode o = JSON.createObjectNode();
        o.put("id", id);
        return o.toString();
    }

    static List<Cartao> cartoes(JsonNode resp) {
        List<Cartao> out = new ArrayList<>();
        for (JsonNode c : resp.path("contents")) {
            JsonNode v = c.path("vacancy");
            JsonNode empresa = c.path("company");
            String id = texto(v, "id");
            String titulo = limparTitulo(texto(v, "title"));
            if (id.isEmpty() || titulo.isEmpty()) {
                continue;
            }
            String nome = EMPRESAS.getOrDefault(texto(empresa, "id"), nomeProprio(texto(empresa, "name")));
            JsonNode local = v.path("localization");
            LocalEscrito l = LocalEscrito.de(texto(local, "city"));
            String uf = l.uf().isEmpty() ? uf(texto(local, "province")) : l.uf();
            out.add(new Cartao(id, titulo, nome, texto(empresa, "tenant"), l.cidade(), uf,
                    modelo(v.path("jobModel"), l.modelo()), data(texto(v.path("publication"), "startDate"))));
        }
        return out;
    }

    /** "29001 | Pessoa Analista..." e "28921 - Pessoa Líder..." → sem o código interno da vaga no começo. */
    static String limparTitulo(String titulo) {
        return titulo.replaceFirst("^\\d+\\s*[|\\-–]\\s*", "").strip();
    }

    /** "CONDOR - CENTRAL" → "Condor - Central": o portal manda muitos nomes em maiúsculas. */
    static String nomeProprio(String nome) {
        if (!nome.equals(nome.toUpperCase())) {
            return nome;
        }
        StringBuilder sb = new StringBuilder();
        for (String p : nome.toLowerCase().split(" ")) {
            sb.append(p.isEmpty() ? "" : Character.toUpperCase(p.charAt(0)) + p.substring(1)).append(' ');
        }
        return sb.toString().strip();
    }

    private static String uf(String province) {
        return province.matches("[A-Za-z]{2}") ? province.toUpperCase() : "";
    }

    /** REMOTE, HYBRID, IN_PERSON; sem nada, o que o texto do local disser. */
    static String modelo(JsonNode jobModel, String doLocal) {
        List<String> m = new ArrayList<>();
        jobModel.forEach(n -> m.add(n.asString("")));
        if (m.contains("REMOTE")) {
            return "remoto";
        }
        if (m.contains("HYBRID")) {
            return "hibrido";
        }
        return m.isEmpty() ? doLocal : "presencial";
    }

    static String descricao(String json) {
        JsonNode v = JSON.readTree(json).path("vacancy");
        StringBuilder sb = new StringBuilder(Textos.htmlParaTexto(texto(v.path("about"), "description")));
        String regime = texto(v, "hiringRegime");
        if (!regime.isEmpty()) {
            sb.append("\n\nContrato: ").append(regime);
        }
        return sb.toString().strip();
    }

    private static Instant data(String iso) {
        try {
            return iso.isEmpty() ? null : LocalDate.parse(iso).atStartOfDay(FUSO).toInstant();
        } catch (Exception e) {
            return null;
        }
    }

    private static String texto(JsonNode j, String campo) {
        JsonNode n = j.path(campo);
        return n.isMissingNode() || n.isNull() ? "" : n.asString().strip();
    }
}
