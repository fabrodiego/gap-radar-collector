package dev.fabrodiego.gapradar.collector.coleta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lista de empresas de um sistema de vagas (Greenhouse, Lever): uma por linha, o código da empresa ou o link da página
 * de vagas, e opcionalmente o nome dela depois de um espaço ("ciandt CI&T"). # começa um comentário.
 */
final class ListaEmpresas {

    private static final Logger log = LoggerFactory.getLogger(ListaEmpresas.class);
    private static final Pattern CODIGO = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private ListaEmpresas() {}

    /** código → nome ("" quando a linha não traz o nome). Sem o arquivo, a lista padrão. */
    static Map<String, String> ler(Path arquivo, Map<String, String> padrao, Pattern link) {
        if (!Files.exists(arquivo)) {
            return padrao;
        }
        try {
            return ler(Files.readString(arquivo, StandardCharsets.UTF_8), link);
        } catch (IOException e) {
            log.warn("Não consegui ler {}: {}", arquivo, e.getMessage());
            return padrao;
        }
    }

    /** {@code link} tem um grupo com o código da empresa dentro do endereço da página de vagas. */
    static Map<String, String> ler(String texto, Pattern link) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String linha : texto.split("\\R")) {
            String l = linha.replaceAll("#.*", "").strip();
            if (l.isEmpty()) {
                continue;
            }
            String[] partes = l.split("\\s+", 2);
            String codigo = partes[0].toLowerCase(Locale.ROOT);
            Matcher m = link.matcher(codigo);
            if (m.find()) {
                codigo = m.group(1);
            }
            if (CODIGO.matcher(codigo).matches()) {
                out.putIfAbsent(codigo, partes.length > 1 ? partes[1].strip() : "");
            }
        }
        return out;
    }
}
