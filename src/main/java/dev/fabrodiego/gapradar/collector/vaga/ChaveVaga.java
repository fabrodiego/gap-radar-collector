package dev.fabrodiego.gapradar.collector.vaga;

import dev.fabrodiego.gapradar.collector.coleta.Textos;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Chave para reconhecer a mesma vaga vinda de sites diferentes (Gupy, Remotar, LinkedIn via Google...):
 * mesma empresa e mesmo cargo, ignorando acentos, pontuação, ordem das palavras e enfeites como
 * "Trabalho Remoto" ou "REF#123".
 */
public final class ChaveVaga {

    private ChaveVaga() {}

    private static final Set<String> RUIDO_TITULO = Set.of("remoto", "remota", "trabalho", "home", "office",
            "hibrido", "hibrida", "presencial", "vaga", "ref", "a", "o", "e", "de", "da", "do", "em", "para", "100");
    private static final Set<String> RUIDO_EMPRESA = Set.of("ltda", "sa", "s", "me", "eireli", "epp", "inc", "grupo");

    /** @return null quando não dá para comparar (sem empresa ou sem título). */
    public static String de(String empresa, String titulo) {
        String e = palavras(empresa, RUIDO_EMPRESA, false);
        String t = palavras(titulo, RUIDO_TITULO, true);
        if (e.isBlank() || t.isBlank() || e.equals("empresa nao informada") || e.equals("confidencial")) {
            return null;
        }
        return e + "|" + t;
    }

    private static String palavras(String texto, Set<String> ruido, boolean ordenar) {
        String s = Textos.normalizar(texto)
                .replaceAll("\\bref\\W*\\d+", " ")
                .replaceAll("[^a-z0-9]+", " ")
                .replaceAll("\\b\\d{4,}\\b", " ")
                .replaceAll("\\b(full|front|back)(stack|end)\\b", "$1 $2");
        var lista = Arrays.stream(s.trim().split("\\s+"))
                .filter(p -> !p.isBlank() && !ruido.contains(p))
                .map(ChaveVaga::sinonimo);
        if (ordenar) {
            return lista.collect(Collectors.toCollection(TreeSet::new)).stream().collect(Collectors.joining(" "));
        }
        return lista.collect(Collectors.joining(" "));
    }

    private static String sinonimo(String p) {
        return switch (p) {
            case "junior" -> "jr";
            case "desenvolvedor", "desenvolvedora", "developer", "programador", "programadora" -> "dev";
            case "estagiario", "estagiaria" -> "estagio";
            default -> p;
        };
    }
}
