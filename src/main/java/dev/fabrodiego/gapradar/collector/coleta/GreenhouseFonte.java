package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jsoup.parser.Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Greenhouse: sistema de vagas de muitas empresas (Stone, C6, QuintoAndar...). Cada uma tem a própria página
 * (job-boards.greenhouse.io/empresa); o Radar lê as empresas de empresas-greenhouse.txt pela API pública de vagas
 * (boards-api.greenhouse.io), que já traz a descrição.
 */
@Component
public class GreenhouseFonte implements FonteVagas {

    static final String API = "https://boards-api.greenhouse.io/v1/boards/";
    static final String ARQUIVO = "empresas-greenhouse.txt";
    static final Pattern LINK = Pattern.compile("greenhouse\\.io/(?:embed/job_board\\?for=)?([a-z0-9_-]+)");
    static final Map<String, String> PADRAO = padrao("btgpactual", "c6bank", "ebanx", "getnet", "gympass", "inter",
            "jusbrasil", "quintoandar", "stone", "vtex", "wildlifestudios", "xpinc", "blip", "rdstation", "ifoodcarreiras");

    @FunctionalInterface
    interface Http {
        String get(URI uri, String empresa) throws IOException, InterruptedException;
    }

    private static final Logger log = LoggerFactory.getLogger(GreenhouseFonte.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path arquivo;
    private final Http http;

    @Autowired
    public GreenhouseFonte(@Value("${radar.home:.}") String home) {
        this(home, comHttpJson("Greenhouse"));
    }

    GreenhouseFonte(String home, Http http) {
        this.arquivo = Path.of(home, ARQUIVO);
        this.http = http;
    }

    static Http comHttpJson(String site) {
        HttpJson json = new HttpJson();
        return (uri, empresa) -> json.get(uri, site + " (" + empresa + ")", Map.of());
    }

    static Map<String, String> padrao(String... codigos) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String c : codigos) {
            m.put(c, "");
        }
        return m;
    }

    @Override
    public String nome() {
        return "greenhouse";
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        return buscarTodas(ListaEmpresas.ler(arquivo, PADRAO, LINK), "Greenhouse",
                (codigo, nome) -> converter(http.get(URI.create(API + codigo + "/jobs?content=true"), codigo), nome));
    }

    @FunctionalInterface
    interface BuscaEmpresa {
        List<Vaga> buscar(String codigo, String nome) throws IOException, InterruptedException;
    }

    /** Uma empresa por vez; uma empresa que saiu do sistema não derruba as outras. */
    static List<Vaga> buscarTodas(Map<String, String> empresas, String site, BuscaEmpresa busca)
            throws IOException, InterruptedException {
        Map<String, Vaga> porId = new LinkedHashMap<>();
        List<String> erros = new ArrayList<>();
        for (var e : empresas.entrySet()) {
            try {
                busca.buscar(e.getKey(), e.getValue()).forEach(v -> porId.putIfAbsent(v.id(), v));
            } catch (IOException | RuntimeException ex) {
                log.warn("{}: {} falhou: {}", site, e.getKey(), ex.getMessage());
                erros.add(e.getKey());
            }
            Thread.sleep(200);
        }
        if (!empresas.isEmpty() && erros.size() == empresas.size()) {
            throw new IOException("Nenhuma empresa do " + site + " respondeu: " + String.join(", ", erros));
        }
        return new ArrayList<>(porId.values());
    }

    static List<Vaga> converter(String json, String nomeEmpresa) {
        List<Vaga> out = new ArrayList<>();
        for (JsonNode j : JSON.readTree(json).path("jobs")) {
            String titulo = texto(j, "title");
            String url = texto(j, "absolute_url");
            if (titulo.isEmpty() || url.isEmpty()) {
                continue;
            }
            LocalEscrito local = LocalEscrito.de(texto(j.path("location"), "name"));
            String empresa = nomeEmpresa.isEmpty() ? texto(j, "company_name") : nomeEmpresa;
            // a API manda o HTML da descrição escapado (&lt;p&gt;)
            String descricao = Textos.htmlParaTexto(Parser.unescapeEntities(texto(j, "content"), false));
            Instant publicada = data(texto(j, "first_published"));
            out.add(Vaga.nova("greenhouse", titulo, empresa, local.cidade(), local.uf(), local.modelo(), url,
                    descricao, publicada == null ? data(texto(j, "updated_at")) : publicada));
        }
        return out;
    }

    static Instant data(String s) {
        try {
            return s.isEmpty() ? null : OffsetDateTime.parse(s).toInstant();
        } catch (Exception e) {
            return null;
        }
    }

    static String texto(JsonNode j, String campo) {
        JsonNode n = j.path(campo);
        return n.isMissingNode() || n.isNull() ? "" : n.asString().strip();
    }
}
