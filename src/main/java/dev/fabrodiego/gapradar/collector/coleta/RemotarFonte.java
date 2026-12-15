package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Remotar (remotar.com.br): vagas remotas no Brasil, pela API pública que o próprio site usa.
 * Muitas vagas apontam para Gupy, InHire, Sólides etc.: o link guardado é o da candidatura.
 */
@Component
public class RemotarFonte implements FonteVagas {

    static final String BASE = "https://api.remotar.com.br/jobs";
    static final int MAX_PAGINAS = 5;
    static final List<String> TERMOS = List.of("desenvolvedor", "programador", "estágio desenvolvimento",
            "estágio programação", "trainee desenvolvimento", "dev junior");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final HttpJson http = new HttpJson();

    @Override
    public String nome() {
        return "remotar";
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        Map<String, Vaga> porId = new LinkedHashMap<>();
        for (String termo : TERMOS) {
            for (int pagina = 1; pagina <= MAX_PAGINAS; pagina++) {
                String corpo = http.get(urlBusca(termo, pagina), "Remotar", Map.of());
                converter(corpo).forEach(v -> porId.putIfAbsent(v.id(), v));
                Thread.sleep(300);
                if (!temProxima(corpo)) {
                    break;
                }
            }
        }
        return new ArrayList<>(porId.values());
    }

    static URI urlBusca(String termo, int pagina) {
        String q = URLEncoder.encode(termo, StandardCharsets.UTF_8).replace("+", "%20");
        return URI.create(BASE + "?search=" + q + "&page=" + pagina);
    }

    static boolean temProxima(String json) {
        JsonNode meta = JSON.readTree(json).path("meta");
        return meta.path("current_page").asInt(0) < meta.path("last_page").asInt(0);
    }

    static List<Vaga> converter(String json) {
        List<Vaga> out = new ArrayList<>();
        for (JsonNode j : JSON.readTree(json).path("data")) {
            String titulo = texto(j, "title");
            if (titulo.isEmpty() || j.path("expired").asBoolean(false)) {
                continue;
            }
            String link = texto(j, "externalLink");
            String url = link.startsWith("https://") || link.startsWith("http://") ? link
                    : "https://remotar.com.br/job/" + texto(j, "id");
            String modelo = switch (texto(j, "type")) {
                case "remote" -> "remoto";
                case "hybrid" -> "hibrido";
                default -> "presencial";
            };
            List<String> etiquetas = new ArrayList<>();
            for (JsonNode t : j.path("jobTags")) {
                String nome = texto(t.path("tag"), "name").replaceAll("^[^\\p{L}\\p{N}]+", "").strip();
                if (!nome.isEmpty()) {
                    etiquetas.add(nome);
                }
            }
            String descricao = Textos.htmlParaTexto(texto(j, "description"));
            if (!etiquetas.isEmpty()) {
                descricao = descricao + "\n\nEtiquetas: " + String.join(", ", etiquetas);
            }
            descricao = descricao + salarioInformado(j.path("jobSalary"));
            out.add(Vaga.nova("remotar", titulo, texto(j.path("company"), "name"), texto(j, "city"),
                    texto(j, "state"), modelo, url, descricao, data(texto(j, "createdAt"))));
        }
        return out;
    }

    /** O Remotar guarda o salário fora da descrição; vira uma linha "Salário: R$ x a R$ y" para o estimador ler. */
    static String salarioInformado(JsonNode s) {
        int de = s.path("from").asInt(0);
        int ate = s.path("to").asInt(0);
        if (!"BRL".equals(texto(s, "currency")) || (de <= 0 && ate <= 0)) {
            return "";
        }
        java.text.NumberFormat f = java.text.NumberFormat.getIntegerInstance(new java.util.Locale("pt", "BR"));
        if (de > 0 && ate > de) {
            return "\nSalário: R$ " + f.format(de) + " a R$ " + f.format(ate);
        }
        return "\nSalário: R$ " + f.format(Math.max(de, ate));
    }

    private static java.time.Instant data(String s) {
        try {
            return OffsetDateTime.parse(s).toInstant();
        } catch (Exception e) {
            return null;
        }
    }

    private static String texto(JsonNode j, String campo) {
        JsonNode n = j.path(campo);
        return n.isMissingNode() || n.isNull() ? "" : n.asString().strip();
    }
}
