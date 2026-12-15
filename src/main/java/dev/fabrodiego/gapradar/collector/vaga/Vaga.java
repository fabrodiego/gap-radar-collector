package dev.fabrodiego.gapradar.collector.vaga;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

/**
 * Uma vaga coletada. {@code modelo} é "remoto", "hibrido", "presencial" ou "exterior" (remota de fora, aberta a
 * quem mora no Brasil: a "vaga gringa").
 * Listas nunca são null.
 */
public record Vaga(
        String id,
        String fonte,
        String titulo,
        String empresa,
        String cidade,
        String uf,
        String modelo,
        String url,
        String descricao,
        Instant publicadaEm,
        Instant coletadaEm,
        List<String> obrigatorias,
        List<String> desejaveis) {

    public Vaga {
        obrigatorias = obrigatorias == null ? List.of() : List.copyOf(obrigatorias);
        desejaveis = desejaveis == null ? List.of() : List.copyOf(desejaveis);
    }

    public static Vaga nova(String fonte, String titulo, String empresa, String cidade, String uf, String modelo,
            String url, String descricao, Instant publicadaEm) {
        return new Vaga(idPara(fonte, url), fonte, titulo, empresa, cidade, uf, modelo, url, descricao, publicadaEm,
                Instant.now(), List.of(), List.of());
    }

    private static final java.util.regex.Pattern GUPY_JOB_B64 = java.util.regex.Pattern.compile("/job/([A-Za-z0-9+/=_-]+)");
    private static final java.util.regex.Pattern GUPY_JOBS_NUM = java.util.regex.Pattern.compile("/jobs/(\\d+)");
    private static final java.util.regex.Pattern INDEED_JK = java.util.regex.Pattern.compile("(?:^|&)v?jk=([A-Za-z0-9]+)");
    private static final java.util.regex.Pattern JOB_ID =java.util.regex.Pattern.compile("\"jobId\"\\s*:\\s*(\\d+)");

    /**
     * Hash curto do URL sem query string nem fragmento: o mesmo anúncio vira o mesmo id.
     * Na Gupy, o mesmo anúncio tem vários links (portal com o id em base64, página da empresa com o número),
     * então o id sai do número da vaga.
     */
    public static String idPara(String fonte, String url) {
        String base = url;
        String origem = fonte;
        try {
            URI u = URI.create(url.trim());
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase();
            base = host + u.getPath();
            // no Indeed o caminho é sempre /viewjob: a vaga é o ?jk=
            var jk = INDEED_JK.matcher(u.getRawQuery() == null ? "" : u.getRawQuery());
            if (host.contains("indeed.") && jk.find()) {
                base += "?jk=" + jk.group(1);
            }
            if (host.endsWith("gupy.io")) {
                String jobId = jobIdGupy(u.getPath());
                if (jobId != null) {
                    base = "gupy-job:" + jobId;
                    origem = "gupy"; // a mesma vaga da Gupy divulgada por outro site não duplica
                }
            }
        } catch (IllegalArgumentException e) {
            int q = base.indexOf('?');
            if (q >= 0) {
                base = base.substring(0, q);
            }
        }
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((origem + "|" + base).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 8);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String jobIdGupy(String path) {
        if (path == null) {
            return null;
        }
        var num = GUPY_JOBS_NUM.matcher(path);
        if (num.find()) {
            return num.group(1);
        }
        var b64 = GUPY_JOB_B64.matcher(path);
        if (b64.find()) {
            try {
                String json = new String(java.util.Base64.getUrlDecoder().decode(
                        b64.group(1).replace('+', '-').replace('/', '_')), StandardCharsets.UTF_8);
                var id = JOB_ID.matcher(json);
                return id.find() ? id.group(1) : null;
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return null;
    }

    public Vaga comClassificacao(List<String> obrigatorias, List<String> desejaveis) {
        return new Vaga(id, fonte, titulo, empresa, cidade, uf, modelo, url, descricao, publicadaEm, coletadaEm,
                obrigatorias, desejaveis);
    }

    public Vaga comModelo(String novo) {
        return new Vaga(id, fonte, titulo, empresa, cidade, uf, novo, url, descricao, publicadaEm, coletadaEm,
                obrigatorias, desejaveis);
    }
}
