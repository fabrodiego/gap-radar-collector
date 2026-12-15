package dev.fabrodiego.gapradar.collector.vaga;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Classifica a vaga por palavras-chave. O título decide primeiro; só se nenhuma regra casar nele é que a descrição
 * entra (vence o segmento com mais ocorrências; empate vai para o de maior precedência).
 *
 * <p>Precedência (a primeira que casar vence): QA, DEVOPS, DADOS, INFRA, ANALISTA_SISTEMAS, DEV, OUTRO.
 * Os mais específicos vêm antes de DEV porque o título costuma ter os dois ("Engenheiro de Dados", "Dev QA",
 * "Analista de Sistemas e Suporte"); DEV, o mais genérico, fica por último.
 */
public final class SegmentoClassifier {

    private static final Map<Segmento, Pattern> REGRAS = new LinkedHashMap<>();

    static {
        REGRAS.put(Segmento.QA, regex("qa", "tests?\\w*", "testing", "quality", "tester\\w*", "qualidade de software"));
        REGRAS.put(Segmento.DEVOPS, regex("devops", "sre", "platform", "cloud engineer\\w*", "engenheiro de nuvem"));
        REGRAS.put(Segmento.DADOS, regex("dados", "data", "bi", "analytics", "cientista\\w*", "machine learning"));
        REGRAS.put(Segmento.INFRA, regex("infra\\w*", "suporte", "redes?", "sysadmin", "n1", "n2", "help ?desk"));
        REGRAS.put(Segmento.ANALISTA_SISTEMAS, regex("analista de sistemas?", "analista de requisitos",
                "analista funcional", "analista de negocios? ti"));
        REGRAS.put(Segmento.DEV, regex("devs?", "desenvolv\\w+", "engenheiro de software", "software engineer\\w*",
                "programador\\w*", "developer\\w*", "back-?end", "front-?end", "full-? ?stack", "mobile"));
    }

    private SegmentoClassifier() {}

    public static Segmento classificar(String titulo, String descricao) {
        Segmento doTitulo = decidir(normalizar(titulo));
        if (doTitulo != Segmento.OUTRO) {
            return doTitulo;
        }
        String desc = normalizar(descricao);
        Segmento melhor = Segmento.OUTRO;
        long max = 0;
        for (var e : REGRAS.entrySet()) {
            long n = e.getValue().matcher(desc).results().count();
            if (n > max) {
                max = n;
                melhor = e.getKey();
            }
        }
        return melhor;
    }

    private static Segmento decidir(String texto) {
        for (var e : REGRAS.entrySet()) {
            if (e.getValue().matcher(texto).find()) {
                return e.getKey();
            }
        }
        return Segmento.OUTRO;
    }

    private static Pattern regex(String... termos) {
        return Pattern.compile("(?<![a-z0-9])(?:" + String.join("|", termos) + ")(?![a-z0-9])");
    }

    private static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }
}
