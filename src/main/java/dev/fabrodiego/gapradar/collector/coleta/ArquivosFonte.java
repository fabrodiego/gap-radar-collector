package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Vagas que outro programa salvou em arquivo: cada .json em dados/entrada entra na próxima coleta e depois vai para
 * dados/entrada/lidos. Aceita uma lista de vagas ou um objeto com a lista em "jobs" ou "vagas", com os campos em
 * português ou inglês (titulo/title, empresa/company, local/location, url/link/jobUrl/job_url,
 * descricao/description, data/listDate/date_posted). O arquivo do JobSpy (pandas, job_url e date_posted) também serve.
 * Vaga com id "mock-..." é exemplo inventado por alguns raspadores quando o site bloqueia, e fica de fora.
 */
@Component
public class ArquivosFonte implements FonteVagas {

    static final String PASTA = "dados/entrada";

    private static final Logger log = LoggerFactory.getLogger(ArquivosFonte.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final DateTimeFormatter CARIMBO = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-");

    private final Path pasta;

    public ArquivosFonte(@Value("${radar.home:.}") String home) {
        this.pasta = Path.of(home).resolve(PASTA);
    }

    @Override
    public String nome() {
        return "arquivos";
    }

    @Override
    public boolean ativa() {
        return !arquivos().isEmpty();
    }

    private List<Path> arquivos() {
        if (!Files.isDirectory(pasta)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(pasta)) {
            return s.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".json"))
                    .sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    @Override
    public List<Vaga> buscar() throws IOException {
        List<Vaga> out = new ArrayList<>();
        Path lidos = pasta.resolve("lidos");
        for (Path arq : arquivos()) {
            List<Vaga> doArquivo;
            try {
                // o PowerShell 5 (Out-File -Encoding utf8) grava a marca BOM no início, que o leitor de JSON recusa
                doArquivo = vagas(JSON.readTree(Files.readString(arq).replaceFirst("^﻿", "")));
            } catch (Exception e) {
                log.warn("Arquivo de vagas {} não deu para ler: {}", arq.getFileName(), e.getMessage());
                Files.move(arq, arq.resolveSibling(arq.getFileName() + ".erro"), StandardCopyOption.REPLACE_EXISTING);
                continue;
            }
            out.addAll(doArquivo);
            Files.createDirectories(lidos);
            String carimbo = CARIMBO.format(java.time.LocalDateTime.now());
            Files.move(arq, lidos.resolve(carimbo + arq.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            log.info("Arquivo {}: {} vagas", arq.getFileName(), doArquivo.size());
        }
        return out;
    }

    static List<Vaga> vagas(JsonNode raiz) {
        JsonNode lista = raiz.isArray() ? raiz : raiz.has("jobs") ? raiz.path("jobs") : raiz.path("vagas");
        List<Vaga> out = new ArrayList<>();
        for (JsonNode j : lista) {
            if (campo(j, "id").toLowerCase().startsWith("mock-")) {
                continue;
            }
            String url = campo(j, "url", "link", "jobUrl", "job_url");
            String titulo = campo(j, "titulo", "title", "position");
            if (!url.startsWith("http") || titulo.isBlank()) {
                continue;
            }
            String host = host(url);
            boolean linkedin = host.endsWith("linkedin.com");
            if (linkedin && url.contains("?")) {
                url = url.substring(0, url.indexOf('?')); // tira os parâmetros de rastreio: o mesmo link, sempre igual
            }
            // no Indeed o ?jk= é o id da vaga: o link fica como veio
            String fonte = linkedin ? "linkedin" : host.endsWith("indeed.com") ? "indeed" : "arquivo";
            LocalEscrito local = LocalEscrito.de(campo(j, "local", "location"));
            out.add(Vaga.nova(fonte, titulo, campo(j, "empresa", "company"),
                    local.cidade(), local.uf(), local.modelo(), url, campo(j, "descricao", "description"),
                    data(campo(j, "data", "listDate", "date", "date_posted", "publicadaEm"))));
        }
        return out;
    }

    private static String campo(JsonNode j, String... nomes) {
        for (String n : nomes) {
            String v = j.path(n).asString("").strip();
            if (!v.isEmpty()) {
                return v;
            }
        }
        return "";
    }

    private static String host(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? "" : h.toLowerCase();
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static Instant data(String s) {
        if (s.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(s).toInstant();
        } catch (Exception e) {
            // só a data
        }
        try {
            return LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (Exception e) {
            return null;
        }
    }
}
