package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Repositórios de vagas da comunidade dev brasileira no GitHub: cada issue aberta é uma vaga.
 * Sem token a API do GitHub permite 60 pedidos por hora, e a coleta usa 4.
 */
@Component
public class GithubVagasFonte implements FonteVagas {

    static final List<String> REPOS = List.of("backend-br/vagas", "frontendbr/vagas", "react-brasil/vagas",
            "soujava/vagas-java");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern EMPRESA = Pattern.compile("@\\s*([^\\[\\]|@]{2,60})$");
    private final HttpJson http = new HttpJson();

    @Override
    public String nome() {
        return "github";
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        Map<String, String> cab = new LinkedHashMap<>();
        cab.put("Accept", "application/vnd.github+json");
        String token = System.getenv("GITHUB_TOKEN");
        if (token != null && !token.isBlank()) {
            cab.put("Authorization", "Bearer " + token.strip());
        }
        List<Vaga> todas = new ArrayList<>();
        for (String repo : REPOS) {
            URI uri = URI.create("https://api.github.com/repos/" + repo + "/issues?state=open&per_page=100");
            todas.addAll(converter(http.get(uri, "GitHub (" + repo + ")", cab), repo));
            Thread.sleep(300);
        }
        return todas;
    }

    static List<Vaga> converter(String json, String repo) {
        List<Vaga> out = new ArrayList<>();
        for (JsonNode i : JSON.readTree(json)) {
            if (i.has("pull_request")) {
                continue;
            }
            String titulo = texto(i, "title");
            String url = texto(i, "html_url");
            if (titulo.isEmpty() || !url.startsWith("https://github.com/")) {
                continue;
            }
            List<String> etiquetas = new ArrayList<>();
            for (JsonNode l : i.path("labels")) {
                String nome = texto(l, "name").replaceAll("^[^\\p{L}\\p{N}]+", "").strip();
                if (!nome.isEmpty()) {
                    etiquetas.add(nome);
                }
            }
            String corpo = texto(i, "body").replaceAll("(?m)^\\s*#{1,6}\\s*", "").replaceAll("(?m)^(\\s*)\\* ", "$1- ")
                    .replace("**", "");
            String descricao = corpo + (etiquetas.isEmpty() ? "" : "\n\nEtiquetas: " + String.join(", ", etiquetas));
            String sobreModelo = titulo + " " + String.join(" ", etiquetas);
            out.add(Vaga.nova("github", titulo, empresa(titulo),
                    ImportadorManual.cidadeNoTexto(titulo + "\n" + corpo), "", modelo(sobreModelo, corpo), url,
                    descricao, data(texto(i, "created_at"))));
        }
        return out;
    }

    /** Título e etiquetas mandam; se não dizem nada, olha o texto. */
    private static String modelo(String tituloEEtiquetas, String corpo) {
        String t = Textos.normalizar(tituloEEtiquetas);
        if (t.contains("hibrid")) {
            return "hibrido";
        }
        if (t.contains("remot")) {
            return "remoto";
        }
        if (t.contains("presencial")) {
            return "presencial";
        }
        return ImportadorManual.modeloNoTexto(corpo);
    }

    private static String empresa(String titulo) {
        Matcher m = EMPRESA.matcher(titulo.strip());
        return m.find() ? m.group(1).strip() : "";
    }

    private static Instant data(String s) {
        try {
            return Instant.parse(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static String texto(JsonNode j, String campo) {
        JsonNode n = j.path(campo);
        return n.isMissingNode() || n.isNull() ? "" : n.asString().strip();
    }
}
