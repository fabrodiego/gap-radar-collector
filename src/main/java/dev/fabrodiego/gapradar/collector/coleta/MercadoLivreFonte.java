package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import dev.fabrodiego.gapradar.collector.vaga.VagaRepository;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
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

/**
 * Mercado Livre (careers-meli.mercadolibre.com): o site de vagas é do Eightfold, que tem uma API pública de busca
 * (a mesma que a página usa, sem login). O Radar busca alguns termos de tecnologia no Brasil, descarta pelo título o
 * que é sênior ou de outra área e abre só a página de vaga nova, devagar e com limite por coleta.
 */
@Component
public class MercadoLivreFonte implements FonteVagas {

    static final String SITE = "https://mercadolibre.eightfold.ai";
    static final String DOMINIO = "mercadolibre.com";
    static final List<String> TERMOS = List.of("software", "desenvolvedor", "developer", "dados", "qa");
    static final int POR_PAGINA = 10;
    static final int MAX_PAGINAS = 3;
    /** Páginas de vaga por coleta, no máximo: as que sobrarem ficam para a próxima. */
    static final int MAX_DETALHES = 15;

    @FunctionalInterface
    interface Http {
        String get(URI uri) throws IOException, InterruptedException;
    }

    private static final Logger log = LoggerFactory.getLogger(MercadoLivreFonte.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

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
    public MercadoLivreFonte(FiltroVagas filtro, VagaRepository repo) {
        this(filtro, id -> repo.buscar(id).isPresent(), comHttpJson(), 3000);
    }

    MercadoLivreFonte(FiltroVagas filtro, Predicate<String> jaConhecida, Http http, long pausaMs) {
        this.filtro = filtro;
        this.jaConhecida = jaConhecida;
        this.http = http;
        this.pausaMs = pausaMs;
    }

    private static Http comHttpJson() {
        HttpJson h = new HttpJson();
        return uri -> h.get(uri, "Mercado Livre", Map.of());
    }

    @Override
    public String nome() {
        return "mercadolivre";
    }

    /** Um resultado da busca, antes de abrir a página da vaga. */
    record Cartao(long id, String titulo, String local, String modelo, Instant publicada) {
        String url() {
            return SITE + "/careers/job/" + id;
        }

        Vaga comoVaga(String descricao) {
            LocalEscrito l = LocalEscrito.de(local);
            return Vaga.nova("mercadolivre", titulo, "Mercado Livre", modelo.equals("remoto") ? "" : l.cidade(),
                    l.uf(), modelo, url(), descricao, publicada);
        }
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        Map<Long, Cartao> cartoes = new LinkedHashMap<>();
        for (String termo : TERMOS) {
            for (int p = 0; p < MAX_PAGINAS; p++) {
                List<Cartao> pagina = cartoes(http.get(urlBusca(termo, p * POR_PAGINA)));
                pagina.forEach(c -> cartoes.putIfAbsent(c.id(), c));
                Thread.sleep(pausaMs);
                if (pagina.size() < POR_PAGINA) {
                    break;
                }
            }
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
            out.add(c.comoVaga(descricao(http.get(urlDetalhe(c.id())))));
        }
        log.info("Mercado Livre: {} vagas na busca, {} abertas", cartoes.size(), out.size());
        return out;
    }

    static URI urlBusca(String termo, int inicio) {
        String q = URLEncoder.encode(termo, StandardCharsets.UTF_8).replace("+", "%20");
        return URI.create(SITE + "/api/pcsx/search?domain=" + DOMINIO + "&query=" + q + "&location=Brazil&start="
                + inicio);
    }

    static URI urlDetalhe(long id) {
        return URI.create(SITE + "/api/pcsx/position_details?position_id=" + id + "&domain=" + DOMINIO);
    }

    /** Só vagas no Brasil: a busca com location=Brazil também traz remotas de outros países. */
    static List<Cartao> cartoes(String json) {
        List<Cartao> out = new ArrayList<>();
        for (JsonNode p : JSON.readTree(json).path("data").path("positions")) {
            long id = p.path("id").asLong(0);
            String titulo = texto(p, "name");
            String local = localNoBrasil(p.path("locations"));
            if (id == 0 || titulo.isEmpty() || local == null) {
                continue;
            }
            long ts = p.path("postedTs").asLong(0);
            out.add(new Cartao(id, titulo, local, modelo(texto(p, "workLocationOption")),
                    ts > 0 ? Instant.ofEpochSecond(ts) : null));
        }
        return out;
    }

    /**
     * O local mais preciso no Brasil ("São Paulo, SP, Brasil" vale mais que "Sudeste,Brazil"), ou null se nenhum
     * local é no Brasil.
     */
    static String localNoBrasil(JsonNode locais) {
        String regiao = null;
        for (JsonNode l : locais) {
            String s = l.asString("").strip();
            String n = Textos.normalizar(s);
            if (!n.contains("brasil") && !n.contains("brazil")) {
                continue;
            }
            if (s.split(",").length >= 3) {
                return s;
            }
            regiao = regiao == null ? s : regiao;
        }
        return regiao == null ? null : "";
    }

    static String modelo(String opcao) {
        return switch (opcao) {
            case "remote" -> "remoto";
            case "hybrid" -> "hibrido";
            default -> "presencial";
        };
    }

    static String descricao(String json) {
        JsonNode d = JSON.readTree(json).path("data");
        StringBuilder sb = new StringBuilder(Textos.htmlParaTexto(texto(d, "jobDescription")));
        String area = texto(d, "department");
        if (!area.isEmpty()) {
            sb.append("\n\nÁrea: ").append(area);
        }
        return sb.toString().strip();
    }

    private static String texto(JsonNode j, String campo) {
        JsonNode n = j.path(campo);
        return n.isMissingNode() || n.isNull() ? "" : n.asString().strip();
    }
}
