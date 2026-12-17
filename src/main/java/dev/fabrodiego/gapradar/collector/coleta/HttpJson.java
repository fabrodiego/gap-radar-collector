package dev.fabrodiego.gapradar.collector.coleta;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * GET de JSON das APIs públicas de vagas, com o Radar se identificando como ele mesmo.
 * O HttpClient nasce na primeira chamada: em alguns ambientes ele falha ao iniciar, e isso não deve derrubar o app.
 */
final class HttpJson {

    static final String USER_AGENT = "radar-vagas/0.1 (uso pessoal)";

    private HttpClient http;

    private synchronized HttpClient http() {
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
        }
        return http;
    }

    String get(URI uri, String site, Map<String, String> cabecalhos) throws IOException, InterruptedException {
        HttpRequest.Builder req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json").header("User-Agent", USER_AGENT).GET();
        cabecalhos.forEach(req::setHeader);
        HttpResponse<String> resp = http().send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            throw new IOException(site + " respondeu HTTP " + resp.statusCode());
        }
        return resp.body();
    }

    /** POST com corpo JSON (APIs de busca que recebem o filtro no corpo, como a do portal da Senior). */
    String post(URI uri, String site, String json) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json").header("Content-Type", "application/json")
                .header("User-Agent", USER_AGENT).POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = http().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            throw new IOException(site + " respondeu HTTP " + resp.statusCode());
        }
        return resp.body();
    }
}
