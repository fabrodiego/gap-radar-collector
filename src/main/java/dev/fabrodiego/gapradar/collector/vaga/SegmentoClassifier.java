package dev.fabrodiego.gapradar.collector.vaga;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Classifica a vaga por palavras-chave (sem acento nem maiúscula, pt e en).
 *
 * <p>Precedência: DEVOPS &gt; DADOS &gt; QA &gt; INFRA &gt; PROGRAMACAO &gt; OUTRO. O título decide primeiro; se nenhuma
 * regra casar nele, a descrição desempata: vence o segmento com mais ocorrências de termos fortes (empate vai para o
 * de maior precedência). A descrição usa termos mais específicos que o título: "dados" solto num texto de dev não
 * puxa a vaga para DADOS.
 *
 * <p>Regras especiais: "Engenheiro/Arquiteto de Dados" são DADOS; "Arquiteto de Integrações" é INFRA;
 * "Arquiteto de Software/Soluções" e "Analista de Sistemas" são PROGRAMACAO; "Analista de Suporte" é INFRA;
 * DBA é INFRA; "Cloud Engineer" é INFRA, e DEVOPS se vier com SRE, platform ou CI/CD.
 */
public final class SegmentoClassifier {

    private static final Map<Segmento, Pattern> TITULO = new LinkedHashMap<>();
    private static final Map<Segmento, Pattern> DESCRICAO = new LinkedHashMap<>();
    private static final Pattern CLOUD = regex("cloud( engineer\\w*)?", "engenheiro de nuvem", "nuvem");

    static {
        TITULO.put(Segmento.DEVOPS, regex("dev ?ops", "dev ?sec ?ops", "sre", "site reliability", "platform",
                "plataforma", "ci ?cd", "observabilidade", "observability"));
        TITULO.put(Segmento.DADOS, regex("dados", "data", "bi", "analytics", "etl", "cientista\\w*", "machine learning",
                "ml", "dataviz", "business intelligence", "big data"));
        TITULO.put(Segmento.QA, regex("qa", "q ?a", "tests?\\w*", "testing", "quality", "tester\\w*", "sdet",
                "qualidade de software", "automacao de testes?", "in test"));
        TITULO.put(Segmento.INFRA, regex("infra\\w*", "suporte", "support", "help ?desk", "service ?desk", "redes?",
                "network\\w*", "noc", "sysadmin", "sys admin", "dba", "administrador\\w* de (sistemas|redes|banco\\w*|dados)",
                "n1", "n2", "n3", "datacenter", "arquiteto de integracoes", "integracoes", "database admin\\w*", "banco de dados"));
        TITULO.put(Segmento.PROGRAMACAO, regex("devs?", "desenvolv\\w+", "programa\\w+", "developer\\w*",
                "engenheir\\w* de software", "software (engineer|developer)\\w*", "back ?end", "front ?end",
                "full ?stack", "mobile", "analista de sistemas?", "analista de desenvolvimento",
                "arquiteto de (software|solucoes)", "solutions architect", "software architect", "tech lead",
                "lider tecnico", "java", "python", "react", "angular", "node", "android", "ios", "web", "software"));

        DESCRICAO.put(Segmento.DEVOPS, regex("dev ?ops", "sre", "ci ?cd", "terraform", "observabilidade",
                "site reliability", "infraestrutura como codigo", "infrastructure as code", "pipelines? de deploy"));
        DESCRICAO.put(Segmento.DADOS, regex("engenharia de dados", "data engineer\\w*", "power ?bi", "etl",
                "data warehouse", "data lake", "pipelines? de dados", "business intelligence", "machine learning",
                "cientista de dados", "data science", "analytics", "dataviz"));
        DESCRICAO.put(Segmento.QA, regex("testes? automatizados?", "automacao de testes?", "selenium", "cypress",
                "qa", "plano de testes?", "casos? de teste", "sdet"));
        DESCRICAO.put(Segmento.INFRA, regex("infraestrutura", "active directory", "noc", "dba", "redes",
                "suporte tecnico", "help ?desk", "service ?desk", "sysadmin", "servidores", "datacenter"));
        DESCRICAO.put(Segmento.PROGRAMACAO, regex("desenvolvimento de (software|sistemas|aplicacoes|apis?)",
                "programacao", "back ?end", "front ?end", "full ?stack", "developer", "desenvolvedor\\w*", "java",
                "spring", "react", "angular", "python", "c#", "\\.net", "node", "microsservicos", "apis?"));
    }

    private SegmentoClassifier() {}

    public static Segmento classificar(String titulo, String descricao) {
        Segmento doTitulo = porTitulo(normalizar(titulo));
        if (doTitulo != Segmento.OUTRO) {
            return doTitulo;
        }
        String desc = normalizar(descricao);
        Segmento melhor = Segmento.OUTRO;
        long max = 0;
        for (var e : DESCRICAO.entrySet()) {
            long n = e.getValue().matcher(desc).results().count();
            if (n > max) {
                max = n;
                melhor = e.getKey();
            }
        }
        return melhor;
    }

    private static Segmento porTitulo(String t) {
        for (var e : TITULO.entrySet()) {
            if (e.getValue().matcher(t).find()) {
                return e.getKey();
            }
            // Cloud é infraestrutura (SRE, platform e CI/CD já caíram em DEVOPS), mas "Desenvolvedor Cloud" é dev
            if (e.getKey() == Segmento.INFRA && CLOUD.matcher(t).find()
                    && !TITULO.get(Segmento.PROGRAMACAO).matcher(t).find()) {
                return Segmento.INFRA;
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
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase()
                .replaceAll("data center", "datacenter")
                .replaceAll("administrador\\w* de (banco\\w* de )?dados", "dba")
                .replaceAll("banco\\w* de dados", "dba").replaceAll("[()\\[\\]/|,.\\-—_:;]", " ");
    }
}
