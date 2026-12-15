package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.Segredos;
import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * JSearch (RapidAPI): as vagas do Google Vagas, que junta LinkedIn, Indeed, Glassdoor e outros sites.
 * Precisa de JSEARCH_API_KEY no .env. O plano grátis tem 200 pedidos por mês com limite rígido: a coleta busca uma
 * vez por dia, um pedido por termo, e para em {@link #LIMITE_MENSAL}. Os termos fixos ({@link #SEMPRE}) entram todo
 * dia; os outros ({@link #RODIZIO}) se revezam. Quantos termos por dia depende do que sobrou da cota: dias com o PC
 * desligado deixam pedidos para os outros.
 * O uso fica em dados/jsearch-uso.json.
 */
@Component
public class JSearchFonte implements FonteVagas {

    private static final Logger log = LoggerFactory.getLogger(JSearchFonte.class);

    static final String BASE = "https://jsearch.p.rapidapi.com/search-v2";
    static final int LIMITE_MENSAL = 180;
    static final List<String> SEMPRE = List.of("desenvolvedor júnior remoto", "desenvolvedor júnior em Florianópolis");
    static final List<String> RODIZIO = List.of("desenvolvedor java júnior", "desenvolvedor back-end júnior",
            "estágio desenvolvimento de software", "desenvolvedor full stack júnior", "programador júnior remoto",
            "desenvolvedor front-end júnior react", "analista de sistemas júnior", "trainee desenvolvimento de software",
            "desenvolvedor python júnior", "analista de suporte júnior Florianópolis", "analista de testes QA júnior",
            "desenvolvedor júnior São José SC", "estágio programação remoto", "desenvolvedor spring boot júnior");
    static final int MINIMO_POR_DIA = 3;
    static final int MAXIMO_POR_DIA = 8;
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path arquivoUso;
    private final String chave;
    private final HttpJson http = new HttpJson();

    @Autowired
    public JSearchFonte(@Value("${radar.home}") String home) {
        this(home, Segredos.ler(Path.of(home, ".env"), "JSEARCH_API_KEY"));
    }

    JSearchFonte(String home, String chave) {
        this.arquivoUso = Path.of(home, "dados", "jsearch-uso.json");
        this.chave = chave;
    }

    @Override
    public String nome() {
        return "google";
    }

    public boolean temChave() {
        return chave != null && !chave.isBlank();
    }

    @Override
    public boolean ativa() {
        return ativa(LocalDate.now(FUSO));
    }

    boolean ativa(LocalDate hoje) {
        if (chave == null || chave.isBlank()) {
            return false;
        }
        Uso uso = lerUso();
        boolean jaBuscouHoje = hoje.toString().equals(uso.ultimoDia());
        return !jaBuscouHoje && !termosDoDia(hoje, pedidosNoMes(hoje)).isEmpty();
    }

    /**
     * Os termos de hoje: a cota que sobrou dividida pelos dias que faltam no mês (entre 3 e 8), os fixos primeiro e o
     * resto do rodízio, que anda a cada dia. Vazio quando a cota não dá nem para o mínimo.
     */
    static List<String> termosDoDia(LocalDate hoje, int usados) {
        int sobra = LIMITE_MENSAL - usados;
        int dias = hoje.lengthOfMonth() - hoje.getDayOfMonth() + 1;
        int quantos = Math.min(sobra, Math.max(MINIMO_POR_DIA, Math.min(MAXIMO_POR_DIA, sobra / dias)));
        if (quantos < MINIMO_POR_DIA) {
            return List.of();
        }
        List<String> out = new ArrayList<>(SEMPRE.subList(0, Math.min(SEMPRE.size(), quantos)));
        int inicio = (hoje.getDayOfYear() * (MAXIMO_POR_DIA - SEMPRE.size())) % RODIZIO.size();
        for (int i = 0; out.size() < quantos && i < RODIZIO.size(); i++) {
            out.add(RODIZIO.get((inicio + i) % RODIZIO.size()));
        }
        return out;
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        LocalDate hoje = LocalDate.now(FUSO);
        Map<String, String> cab = Map.of("x-rapidapi-key", chave, "x-rapidapi-host", "jsearch.p.rapidapi.com");
        Map<String, Vaga> porId = new LinkedHashMap<>();
        List<String> termos = termosDoDia(hoje, pedidosNoMes(hoje));
        log.info("JSearch: {} buscas hoje: {}", termos.size(), termos);
        for (String termo : termos) {
            registrar(hoje, 1); // conta antes: pedido que falha também gasta a cota
            converter(http.get(urlBusca(termo), "JSearch", cab)).forEach(v -> porId.putIfAbsent(v.id(), v));
            Thread.sleep(300);
        }
        return new ArrayList<>(porId.values());
    }

    static URI urlBusca(String termo) {
        String q = URLEncoder.encode(termo, StandardCharsets.UTF_8).replace("+", "%20");
        return URI.create(BASE + "?query=" + q + "&num_pages=1&country=br&date_posted=week");
    }

    static List<Vaga> converter(String json) {
        List<Vaga> out = new ArrayList<>();
        JsonNode data = JSON.readTree(json).path("data");
        // v2 (/search-v2): data.jobs + data.cursor; v1: data era a lista
        JsonNode jobs = data.isArray() ? data : data.path("jobs");
        for (JsonNode j : jobs) {
            String titulo = texto(j, "job_title");
            String url = texto(j, "job_apply_link");
            Instant publicada = publicada(j);
            // sem data, o Google costuma estar mostrando anúncio velho (já apareceu vaga de 2023 assim)
            if (titulo.isEmpty() || !url.startsWith("http") || publicada == null) {
                continue;
            }
            String desc = texto(j, "job_description").replaceAll("(?m)^\\s*[•·▪]\\s*", "- ");
            String site = texto(j, "job_publisher");
            String modelo = j.path("job_is_remote").asBoolean(false) ? "remoto"
                    : Textos.normalizar(desc + " " + titulo).contains("hibrid") ? "hibrido" : "presencial";
            String descricao = desc + salario(j) + (site.isEmpty() ? "" : "\n\nPublicada em: " + site);
            out.add(Vaga.nova(fontePorSite(site), titulo, texto(j, "employer_name"), texto(j, "job_city"),
                    texto(j, "job_state"), modelo, url, descricao, publicada));
        }
        return out;
    }

    /** O site de onde o Google pegou a vaga vira a fonte ("linkedin", "indeed"...). */
    static String fontePorSite(String site) {
        String s = Textos.normalizar(site);
        for (String conhecido : List.of("linkedin", "indeed", "glassdoor", "gupy", "catho", "infojobs")) {
            if (s.contains(conhecido)) {
                return conhecido;
            }
        }
        return "google";
    }

    /** Só salário mensal (ou anual, dividido por 12) entra, como linha "Salário: R$ x a R$ y". */
    private static String salario(JsonNode j) {
        double min = j.path("job_min_salary").asDouble(0);
        double max = j.path("job_max_salary").asDouble(0);
        String periodo = texto(j, "job_salary_period").toUpperCase(Locale.ROOT);
        double fator = periodo.equals("MONTH") ? 1 : periodo.equals("YEAR") ? 1 / 12.0 : 0;
        if (fator == 0 || (min <= 0 && max <= 0)) {
            return "";
        }
        java.text.NumberFormat f = java.text.NumberFormat.getIntegerInstance(new Locale("pt", "BR"));
        long a = Math.round(min * fator);
        long b = Math.round(max * fator);
        return a > 0 && b > a ? "\nSalário: R$ " + f.format(a) + " a R$ " + f.format(b)
                : "\nSalário: R$ " + f.format(Math.max(a, b));
    }

    private record Uso(String mes, int pedidos, String ultimoDia) {}

    int pedidosNoMes(LocalDate dia) {
        Uso uso = lerUso();
        return mesDe(dia).equals(uso.mes()) ? uso.pedidos() : 0;
    }

    synchronized void registrar(LocalDate dia, int pedidos) {
        int noMes = pedidosNoMes(dia) + pedidos;
        ObjectNode o = JSON.createObjectNode();
        o.put("mes", mesDe(dia));
        o.put("pedidos", noMes);
        o.put("ultimoDia", dia.toString());
        try {
            Files.createDirectories(arquivoUso.getParent());
            Files.writeString(arquivoUso, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(o));
        } catch (IOException e) {
            log.warn("Não consegui gravar o uso do JSearch em {}", arquivoUso, e);
        }
    }

    private Uso lerUso() {
        try {
            if (Files.exists(arquivoUso)) {
                JsonNode o = JSON.readTree(Files.readString(arquivoUso));
                return new Uso(texto(o, "mes"), o.path("pedidos").asInt(0), texto(o, "ultimoDia"));
            }
        } catch (Exception e) {
            log.warn("Arquivo de uso do JSearch ilegível: {}", arquivoUso, e);
        }
        return new Uso("", 0, "");
    }

    private static String mesDe(LocalDate dia) {
        return dia.getYear() + "-" + String.format("%02d", dia.getMonthValue());
    }

    /** Data ISO quando vem; senão o texto "há 3 dias" que a v2 manda em job_posted_at. */
    private static Instant publicada(JsonNode j) {
        Instant iso = data(texto(j, "job_posted_at_datetime_utc"));
        if (iso != null) {
            return iso;
        }
        long ts = j.path("job_posted_at_timestamp").asLong(0);
        if (ts > 0) {
            return Instant.ofEpochSecond(ts);
        }
        String rel = texto(j, "job_posted_at");
        return rel.isEmpty() ? null : ImportadorManual.publicadaNoTexto(rel, Instant.now());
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
