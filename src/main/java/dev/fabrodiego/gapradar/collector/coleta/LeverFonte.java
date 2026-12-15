package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lever: outro sistema de vagas com página por empresa (jobs.lever.co/empresa). O Radar lê as empresas de
 * empresas-lever.txt pela API pública de vagas (api.lever.co), que já traz a descrição. Só ficam as vagas do Brasil.
 * A API não diz o nome da empresa: ele vai na linha do arquivo ("ciandt CI&T") ou sai do código.
 */
@Component
public class LeverFonte implements FonteVagas {

    static final String API = "https://api.lever.co/v0/postings/";
    static final String ARQUIVO = "empresas-lever.txt";
    static final Pattern LINK = Pattern.compile("lever\\.co/([a-z0-9_-]+)");
    static final Map<String, String> PADRAO = new LinkedHashMap<>(Map.of(
            "ciandt", "CI&T", "neon", "Neon", "swile", "Swile", "kavak", "Kavak"));

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path arquivo;
    private final GreenhouseFonte.Http http;

    @Autowired
    public LeverFonte(@Value("${radar.home:.}") String home) {
        this(home, GreenhouseFonte.comHttpJson("Lever"));
    }

    LeverFonte(String home, GreenhouseFonte.Http http) {
        this.arquivo = Path.of(home, ARQUIVO);
        this.http = http;
    }

    @Override
    public String nome() {
        return "lever";
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        return GreenhouseFonte.buscarTodas(ListaEmpresas.ler(arquivo, PADRAO, LINK), "Lever",
                (codigo, nome) -> converter(http.get(URI.create(API + codigo + "?mode=json"), codigo),
                        nome.isEmpty() ? nomePeloCodigo(codigo) : nome));
    }

    static List<Vaga> converter(String json, String empresa) {
        List<Vaga> out = new ArrayList<>();
        for (JsonNode j : JSON.readTree(json)) {
            String titulo = GreenhouseFonte.texto(j, "text");
            String url = GreenhouseFonte.texto(j, "hostedUrl");
            JsonNode cat = j.path("categories");
            String lugar = GreenhouseFonte.texto(cat, "location");
            LocalEscrito local = LocalEscrito.de(lugar);
            boolean gringa = local.modelo().equals("exterior"); // "Remote - LATAM": aba de vagas gringas
            if (titulo.isEmpty() || url.isEmpty() || !(gringa || doBrasil(GreenhouseFonte.texto(j, "country"), lugar))) {
                continue;
            }
            String modelo = gringa ? "exterior" : switch (GreenhouseFonte.texto(j, "workplaceType")) {
                case "remote" -> "remoto";
                case "hybrid" -> "hibrido";
                case "onsite" -> "presencial";
                default -> local.modelo();
            };
            String cidade = modelo.equals("remoto") ? "" : local.cidade();
            long criada = j.path("createdAt").asLong(0);
            out.add(Vaga.nova("lever", titulo, empresa, cidade, local.uf(), modelo, url, descricao(j),
                    criada > 0 ? Instant.ofEpochMilli(criada) : null));
        }
        return out;
    }

    /** Abertura, corpo, listas ("Requisitos", "Diferenciais") e o texto final, na ordem da página. */
    static String descricao(JsonNode j) {
        StringBuilder s = new StringBuilder(GreenhouseFonte.texto(j, "descriptionPlain"));
        for (JsonNode lista : j.path("lists")) {
            s.append("\n\n").append(GreenhouseFonte.texto(lista, "text")).append("\n")
                    .append(Textos.htmlParaTexto(GreenhouseFonte.texto(lista, "content")));
        }
        String fim = GreenhouseFonte.texto(j, "additionalPlain");
        if (!fim.isEmpty()) {
            s.append("\n\n").append(fim);
        }
        return s.toString().strip();
    }

    static boolean doBrasil(String pais, String lugar) {
        if (!pais.isEmpty()) {
            return pais.equalsIgnoreCase("BR");
        }
        String n = Textos.normalizar(lugar);
        return n.contains("brasil") || n.contains("brazil");
    }

    /** "conta-azul" → "Conta Azul". */
    static String nomePeloCodigo(String codigo) {
        StringBuilder s = new StringBuilder();
        for (String p : codigo.split("[-_]+")) {
            if (!p.isEmpty()) {
                s.append(s.isEmpty() ? "" : " ").append(p.substring(0, 1).toUpperCase(Locale.ROOT)).append(p.substring(1));
            }
        }
        return s.toString();
    }
}
