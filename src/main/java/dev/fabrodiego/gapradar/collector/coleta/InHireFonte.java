package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * InHire: cada empresa tem a própria página de vagas (empresa.inhire.app/vagas), sem portal geral. O Radar lê as
 * empresas listadas em empresas-inhire.txt pela API pública que a própria página usa (a empresa vai no cabeçalho
 * X-Tenant). A lista não traz a descrição: só busca o detalhe das vagas que o título e o local não descartam.
 */
@Component
public class InHireFonte implements FonteVagas {

    static final String API = "https://api.inhire.app/job-posts/public/pages";
    static final String ARQUIVO = "empresas-inhire.txt";
    static final List<String> PADRAO = List.of("db1");

    /** GET na API do InHire em nome de uma empresa. Trocado nos testes. */
    @FunctionalInterface
    interface Http {
        String get(URI uri, String empresa) throws IOException, InterruptedException;
    }

    /** Uma linha da lista de vagas da empresa, antes de buscar o detalhe. */
    record Anuncio(String tenant, String empresa, String jobId, String titulo, String modelo, String cidade, String uf,
            boolean brasil) {
        Vaga comoVaga() {
            return Vaga.nova("inhire", titulo, empresa, cidade, uf, modelo, url(tenant, jobId), "", null);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(InHireFonte.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** "empresa" ou "empresa/pagina" (algumas empresas têm páginas de vagas separadas, como cielo/tecnologia). */
    private static final Pattern NOME = Pattern.compile("[a-z0-9-]+(/[a-z0-9-]+)?");
    private static final Pattern LINK = Pattern.compile(
            "(?:https?://)?(?:www\\.)?([a-z0-9-]+)\\.inhire\\.app(?:/(?!vagas\\b)([a-z0-9-]+))?(?:/.*)?");

    private final Path arquivo;
    private final FiltroVagas filtro;
    private final Http http;

    @Autowired
    public InHireFonte(@Value("${radar.home}") String home, FiltroVagas filtro) {
        this(home, filtro, padrao());
    }

    InHireFonte(String home, FiltroVagas filtro, Http http) {
        this.arquivo = Path.of(home, ARQUIVO);
        this.filtro = filtro;
        this.http = http;
    }

    private static Http padrao() {
        HttpJson json = new HttpJson();
        return (uri, empresa) -> json.get(uri, "InHire (" + empresa + ")", Map.of("X-Tenant", tenant(empresa)));
    }

    @Override
    public String nome() {
        return "inhire";
    }

    /** Empresas buscadas ao mesmo tempo: com mais de 100 na lista, uma por vez levaria minutos. */
    static final int EM_PARALELO = 4;

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        List<String> empresas = empresas();
        List<java.util.concurrent.Future<List<Vaga>>> tarefas;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(EM_PARALELO);
        try {
            tarefas = pool.invokeAll(empresas.stream()
                    .map(e -> (java.util.concurrent.Callable<List<Vaga>>) () -> buscarEmpresa(e)).toList());
        } finally {
            pool.shutdownNow();
        }
        Map<String, Vaga> porId = new LinkedHashMap<>();
        List<String> erros = new ArrayList<>();
        for (int i = 0; i < empresas.size(); i++) {
            try {
                tarefas.get(i).get().forEach(v -> porId.putIfAbsent(v.id(), v));
            } catch (java.util.concurrent.ExecutionException e) {
                log.warn("InHire: {} falhou: {}", empresas.get(i), e.getCause().getMessage());
                erros.add(empresas.get(i) + " (" + e.getCause().getMessage() + ")");
            }
        }
        if (!erros.isEmpty() && erros.size() == empresas.size()) {
            throw new IOException("Nenhuma empresa do InHire respondeu: " + String.join(", ", erros));
        }
        return new ArrayList<>(porId.values());
    }

    private List<Vaga> buscarEmpresa(String empresa) throws IOException, InterruptedException {
        String lista = pagina(empresa) == null ? API : API + "/careerPage/" + pagina(empresa);
        List<Vaga> out = new ArrayList<>();
        for (Anuncio a : anuncios(http.get(URI.create(lista), empresa), empresa)) {
            if (!a.brasil() || filtro.descartaPeloAnuncio(a.comoVaga())) {
                continue;
            }
            Thread.sleep(150);
            out.add(converter(http.get(URI.create(API + "/" + a.jobId()), empresa), empresa));
        }
        return out;
    }

    /** As empresas de empresas-inhire.txt (ou a DB1, se o arquivo não existir). */
    List<String> empresas() {
        if (!Files.exists(arquivo)) {
            return PADRAO;
        }
        try {
            return empresas(Files.readString(arquivo, StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("InHire: não consegui ler {}: {}", arquivo, e.getMessage());
            return PADRAO;
        }
    }

    /** Uma empresa por linha: o nome que vem antes de ".inhire.app" ou o link da página de vagas. # = comentário. */
    static List<String> empresas(String texto) {
        var out = new LinkedHashSet<String>();
        for (String linha : texto.split("\\R")) {
            String l = linha.replaceAll("#.*", "").strip().toLowerCase(Locale.ROOT);
            var link = LINK.matcher(l);
            if (link.matches()) {
                l = link.group(2) == null ? link.group(1) : link.group(1) + "/" + link.group(2);
            }
            if (NOME.matcher(l).matches()) {
                out.add(l);
            }
        }
        return List.copyOf(out);
    }

    static List<Anuncio> anuncios(String json, String empresa) {
        JsonNode raiz = JSON.readTree(json);
        String nomeEmpresa = texto(raiz, "tenantName");
        List<Anuncio> out = new ArrayList<>();
        for (JsonNode j : raiz.path("jobsPage")) {
            String jobId = texto(j, "jobId");
            String titulo = texto(j, "displayName");
            if (jobId.isEmpty() || titulo.isEmpty() || !"published".equals(texto(j, "status"))) {
                continue;
            }
            String[] local = texto(j, "location").split("\\s*,\\s*");
            boolean brasil = local[local.length - 1].equalsIgnoreCase("BR");
            String cidade = local.length >= 3 ? local[0] : "";
            String uf = local.length >= 3 ? local[1] : "";
            out.add(new Anuncio(empresa, nomeEmpresa.isEmpty() ? empresa : nomeEmpresa, jobId, titulo,
                    modelo(texto(j, "workplaceType")), cidade, uf, brasil));
        }
        return out;
    }

    static Vaga converter(String json, String empresa) {
        JsonNode j = JSON.readTree(json);
        String[] local = texto(j, "location").split("\\s*,\\s*");
        String cidade = local.length >= 3 ? local[0] : "";
        String uf = local.length >= 3 ? local[1] : "";
        String nomeEmpresa = texto(j, "tenantName");
        Instant publicada = data(texto(j, "lastPublishedAt"));
        if (publicada == null) {
            publicada = data(texto(j, "publishedAt"));
        }
        String titulo = texto(j, "displayName");
        String jobId = texto(j, "jobId");
        Vaga v = Vaga.nova("inhire", titulo, nomeEmpresa.isEmpty() ? empresa : nomeEmpresa, cidade, uf,
                modelo(texto(j, "workplaceType")), url(empresa, jobId, titulo),
                Textos.htmlParaTexto(texto(j, "description")), publicada);
        // O id continua vindo do link sem o nome da vaga: título editado não vira vaga nova.
        return new Vaga(Vaga.idPara("inhire", url(empresa, jobId)), v.fonte(), v.titulo(), v.empresa(), v.cidade(),
                v.uf(), v.modelo(), v.url(), v.descricao(), v.publicadaEm(), v.coletadaEm(), v.obrigatorias(),
                v.desejaveis());
    }

    /** Endereço base da vaga, sem o nome no fim: identifica a vaga, mas a página do InHire não abre assim. */
    static String url(String empresa, String jobId) {
        String pagina = pagina(empresa);
        return "https://" + tenant(empresa) + ".inhire.app/" + (pagina == null ? "" : pagina + "/") + "vagas/" + jobId;
    }

    /** O link que abre: a página de vagas do InHire só reconhece /vagas/{id}/{nome-da-vaga}. */
    static String url(String empresa, String jobId, String titulo) {
        return url(empresa, jobId) + "/" + slug(titulo);
    }

    /** "Desenvolvedor Fullstack Júnior - Java & Angular" → "desenvolvedor-fullstack-junior-java-and-angular". */
    static String slug(String titulo) {
        String s = java.text.Normalizer.normalize(titulo == null ? "" : titulo, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replace("&", " and ").replace("|", " or ")
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "-" : s;
    }

    /** "cielo/tecnologia" → "cielo" (vai no cabeçalho X-Tenant). */
    static String tenant(String empresa) {
        int barra = empresa.indexOf('/');
        return barra < 0 ? empresa : empresa.substring(0, barra);
    }

    /** "cielo/tecnologia" → "tecnologia"; null para a página principal da empresa. */
    static String pagina(String empresa) {
        int barra = empresa.indexOf('/');
        return barra < 0 ? null : empresa.substring(barra + 1);
    }

    private static String modelo(String workplaceType) {
        return switch (workplaceType.toLowerCase(Locale.ROOT)) {
            case "remote" -> "remoto";
            case "hybrid" -> "hibrido";
            default -> "presencial";
        };
    }

    private static Instant data(String texto) {
        try {
            return texto.isEmpty() ? null : Instant.parse(texto);
        } catch (Exception e) {
            return null;
        }
    }

    private static String texto(JsonNode j, String campo) {
        JsonNode n = j.path(campo);
        return n.isMissingNode() || n.isNull() ? "" : n.asString().strip();
    }
}
