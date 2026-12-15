package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import dev.fabrodiego.gapradar.collector.vaga.VagaRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Confere se as vagas abertas continuam publicadas, e marca aberta=false as que a
 * empresa tirou do ar. Só onde o site diz isso com clareza (Gupy, InHire, Greenhouse, Lever, Trampos, GitHub);
 * nos outros (LinkedIn, Indeed, Programathor...) a vaga fica como está. Cada vaga é conferida no máximo a cada ciclo de 8h.
 */
@Component
public class VagasEncerradas {

    public enum Situacao { ABERTA, ENCERRADA, NAO_SEI }

    record Resposta(int status, String corpo, String destino) {}

    @FunctionalInterface
    interface Http {
        Resposta get(URI uri, Map<String, String> cabecalhos) throws IOException, InterruptedException;
    }

    static final int POR_VEZ = 60;
    static final Duration DE_NOVO = Duration.ofHours(7);

    private static final Logger log = LoggerFactory.getLogger(VagasEncerradas.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final Pattern NEXT_DATA = Pattern.compile(
            "<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", Pattern.DOTALL);
    private static final Pattern INHIRE = Pattern.compile("/vagas/([0-9a-f-]{36})");
    private static final Pattern GREENHOUSE = Pattern.compile("^/([^/]+)/jobs/(\\d+)");
    private static final Pattern LEVER = Pattern.compile("^/([^/]+)/([0-9a-f-]{36})");
    private static final Pattern TRAMPOS = Pattern.compile("^/oportunidades/(\\d+)");
    private static final Pattern GITHUB = Pattern.compile("^/([^/]+)/([^/]+)/issues/(\\d+)");

    private final VagaRepository repo;
    private final Http http;
    private final long pausaMs;
    private volatile int ultimas;

    @Autowired
    public VagasEncerradas(VagaRepository repo) {
        this(repo, padrao(), 700);
    }

    VagasEncerradas(VagaRepository repo, Http http, long pausaMs) {
        this.repo = repo;
        this.http = http;
        this.pausaMs = pausaMs;
    }

    /** Confere até 60 vagas e devolve quantas estavam encerradas. */
    public synchronized int conferir() {
        Instant agora = Instant.now();
        List<Vaga> lista = repo.abertasParaConferir(agora.minus(DE_NOVO), POR_VEZ);
        int encerradas = 0;
        ultimas = lista.size();
        for (Vaga v : lista) {
            Situacao s;
            try {
                s = situacao(v.url());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                s = Situacao.NAO_SEI; // sem internet ou site fora do ar: tenta de novo no próximo ciclo
            }
            repo.marcarConferida(v.id(), agora);
            if (s == Situacao.ENCERRADA) {
                repo.encerrar(v.id(), agora);
                encerradas++;
            }
        }
        if (!lista.isEmpty()) {
            log.info("Vagas encerradas: conferi {}, {} saíram do ar", lista.size(), encerradas);
        }
        return encerradas;
    }

    /** Quantas vagas a última chamada de {@link #conferir()} verificou. */
    public int ultimasVerificadas() {
        return ultimas;
    }

    Situacao situacao(String url) throws IOException, InterruptedException {
        URI u;
        try {
            u = URI.create(url.strip());
        } catch (IllegalArgumentException e) {
            return Situacao.NAO_SEI;
        }
        String host = u.getHost() == null ? "" : u.getHost().toLowerCase();
        String caminho = u.getPath() == null ? "" : u.getPath();
        Matcher m;
        if (host.endsWith(".gupy.io")) {
            String job = Vaga.jobIdGupy(caminho);
            return job == null ? Situacao.NAO_SEI : gupy(get("https://" + host + "/jobs/" + job, Map.of()));
        }
        if (host.endsWith(".inhire.app") && (m = INHIRE.matcher(caminho)).find()) {
            String tenant = host.substring(0, host.indexOf('.'));
            Resposta r = get("https://api.inhire.app/job-posts/public/pages/" + m.group(1), Map.of("X-Tenant", tenant));
            if (r.status() == 404) {
                return Situacao.ENCERRADA;
            }
            return r.status() == 200 ? porStatus(json(r).path("status").asString("")) : Situacao.NAO_SEI;
        }
        if (host.endsWith("greenhouse.io") && (m = GREENHOUSE.matcher(caminho)).find()) {
            return porCodigo(get("https://boards-api.greenhouse.io/v1/boards/" + m.group(1) + "/jobs/" + m.group(2),
                    Map.of()));
        }
        if (host.equals("jobs.lever.co") && (m = LEVER.matcher(caminho)).find()) {
            return porCodigo(get("https://api.lever.co/v0/postings/" + m.group(1) + "/" + m.group(2), Map.of()));
        }
        if (host.endsWith("trampos.co") && (m = TRAMPOS.matcher(caminho)).find()) {
            Resposta r = get("https://trampos.co/api/v2/opportunities/" + m.group(1), Map.of());
            if (r.status() == 404 || r.status() == 200 && "not_found".equals(json(r).path("status").asString(""))) {
                return Situacao.ENCERRADA;
            }
            return r.status() == 200 ? Situacao.ABERTA : Situacao.NAO_SEI;
        }
        if (host.equals("github.com") && (m = GITHUB.matcher(caminho)).find()) {
            Resposta r = get("https://api.github.com/repos/" + m.group(1) + "/" + m.group(2) + "/issues/"
                    + m.group(3), Map.of("Accept", "application/vnd.github+json"));
            if (r.status() == 404) {
                return Situacao.ENCERRADA;
            }
            return r.status() != 200 ? Situacao.NAO_SEI
                    : "closed".equals(json(r).path("state").asString("")) ? Situacao.ENCERRADA : Situacao.ABERTA;
        }
        return Situacao.NAO_SEI;
    }

    /**
     * Página da vaga na Gupy: a vaga que saiu do ar manda para o login; a que existe diz o status ("published" é
     * aberta) e até quando recebe candidaturas.
     */
    static Situacao gupy(Resposta r) {
        if (r.status() == 404 || r.status() / 100 == 3 && r.destino() != null && r.destino().contains("signin")) {
            return Situacao.ENCERRADA;
        }
        if (r.status() != 200) {
            return Situacao.NAO_SEI;
        }
        Matcher m = NEXT_DATA.matcher(r.corpo());
        if (!m.find()) {
            return Situacao.NAO_SEI;
        }
        JsonNode job = JSON.readTree(m.group(1)).path("props").path("pageProps").path("job");
        String status = job.path("status").asString("");
        if (status.isEmpty()) {
            return Situacao.NAO_SEI;
        }
        if (!status.equals("published")) {
            return Situacao.ENCERRADA;
        }
        String expira = job.path("expiresAt").asString("");
        try {
            if (!expira.isEmpty() && LocalDate.parse(expira.substring(0, 10)).isBefore(LocalDate.now(FUSO))) {
                return Situacao.ENCERRADA;
            }
        } catch (RuntimeException e) {
            // data em outro formato: fica com o status
        }
        return Situacao.ABERTA;
    }

    private static Situacao porStatus(String status) {
        if (status.isEmpty()) {
            return Situacao.NAO_SEI;
        }
        return status.equals("published") ? Situacao.ABERTA : Situacao.ENCERRADA;
    }

    private static Situacao porCodigo(Resposta r) {
        return r.status() == 404 || r.status() == 410 ? Situacao.ENCERRADA
                : r.status() == 200 ? Situacao.ABERTA : Situacao.NAO_SEI;
    }

    private static JsonNode json(Resposta r) {
        try {
            return JSON.readTree(r.corpo());
        } catch (RuntimeException e) {
            return JSON.createObjectNode();
        }
    }

    private Resposta get(String url, Map<String, String> cabecalhos) throws IOException, InterruptedException {
        if (pausaMs > 0) {
            Thread.sleep(pausaMs);
        }
        return http.get(URI.create(url), cabecalhos);
    }

    private static Http padrao() {
        HttpClient cliente = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        return (uri, cab) -> {
            HttpRequest.Builder b = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(25))
                    .header("User-Agent", HttpJson.USER_AGENT).GET();
            cab.forEach(b::header);
            HttpResponse<String> r = cliente.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Resposta(r.statusCode(), r.body(), r.headers().firstValue("Location").orElse(null));
        };
    }
}
