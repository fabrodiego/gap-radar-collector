package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Busca pública do portal da Gupy (a mesma que o site portal.gupy.io usa), sem login.
 * A API não informa o total: a última página é a que vem com menos itens que o limite.
 */
@Component
public class GupyFonte implements FonteVagas {

    static final String BASE = "https://portal.gupy.io/api/job-search/jobs";
    static final int LIMITE = 100;
    static final int MAX_PAGINAS = 3;
    static final List<String> TERMOS = List.of("desenvolvedor junior", "desenvolvedor júnior", "desenvolvedor jr",
            "programador junior", "analista desenvolvedor junior", "estágio desenvolvimento", "estagio programação",
            "estágio desenvolvedor", "trainee desenvolvimento");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern CONFIDENCIAL = Pattern.compile("^(empresa\\s+)?confidencial$", Pattern.CASE_INSENSITIVE);

    /** Criado na primeira busca: em alguns ambientes o HttpClient falha ao iniciar, e isso não deve derrubar o app. */
    private HttpClient http;

    private synchronized HttpClient http() {
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
        }
        return http;
    }

    @Override
    public String nome() {
        return "gupy";
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        Map<String, Vaga> porId = new LinkedHashMap<>();
        for (String termo : TERMOS) {
            for (int pagina = 0; pagina < MAX_PAGINAS; pagina++) {
                HttpRequest req = HttpRequest.newBuilder(urlBusca(termo, pagina * LIMITE))
                        .timeout(Duration.ofSeconds(30)).header("Accept", "application/json")
                        .header("User-Agent", "radar-vagas/0.1 (uso pessoal)").GET().build();
                HttpResponse<String> resp = http().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() != 200) {
                    throw new IOException("Gupy respondeu HTTP " + resp.statusCode() + " para \"" + termo + "\"");
                }
                List<Vaga> vagas = converter(resp.body());
                vagas.forEach(v -> porId.putIfAbsent(v.id(), v));
                Thread.sleep(300);
                if (JSON.readTree(resp.body()).path("data").size() < LIMITE) {
                    break;
                }
            }
        }
        return new ArrayList<>(porId.values());
    }

    static URI urlBusca(String termo, int offset) {
        String q = URLEncoder.encode(termo, StandardCharsets.UTF_8).replace("+", "%20");
        return URI.create(BASE + "?jobName=" + q + "&limit=" + LIMITE + "&offset=" + offset);
    }

    static List<Vaga> converter(String json) {
        List<Vaga> out = new ArrayList<>();
        for (JsonNode j : JSON.readTree(json).path("data")) {
            String titulo = texto(j, "name");
            String url = texto(j, "jobUrl");
            String empresa = texto(j, "careerPageName");
            if (titulo.isEmpty() || !url.startsWith("https://") || empresa.isEmpty()
                    || CONFIDENCIAL.matcher(empresa).matches()) {
                continue;
            }
            String modelo = switch (texto(j, "workplaceType")) {
                case "remote" -> "remoto";
                case "hybrid" -> "hibrido";
                default -> "presencial";
            };
            Instant publicada = null;
            try {
                publicada = Instant.parse(texto(j, "publishedDate"));
            } catch (Exception ignorada) {
                // sem data
            }
            out.add(Vaga.nova("gupy", titulo, empresa, texto(j, "city"), texto(j, "state"), modelo, url,
                    Textos.htmlParaTexto(texto(j, "description")), publicada));
        }
        return out;
    }

    private static String texto(JsonNode j, String campo) {
        JsonNode n = j.path(campo);
        return n.isMissingNode() || n.isNull() ? "" : n.asString().strip();
    }
}
