package dev.fabrodiego.gapradar.collector.tech;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Nomes canônicos de tecnologias e os jeitos como aparecem nas vagas. O perfil.yaml usa os nomes canônicos.
 * Metodologias e soft skills ficam de fora de propósito: só tecnologia decide a faixa.
 */
@Component
public class DicionarioTech {

    private static final String ANTES = "(?<![\\p{L}\\p{N}#+.])";
    private static final String DEPOIS = "(?![\\p{L}\\p{N}#+])";

    private final Map<String, Pattern> padroes = new LinkedHashMap<>();

    public DicionarioTech() {
        // canônico -> alternativas (regex, sem as bordas)
        add("Java", "java(?!\\s*script)");
        add("Spring Boot", "spring\\s*boot", "spring\\s*(framework|mvc|data|security|cloud|batch|webflux)");
        contextual("Spring Boot", "spring", "Java", "Kotlin");
        add("Kotlin", "kotlin");
        add("JavaScript", "javascript", "js", "ecmascript", "es6");
        add("TypeScript", "typescript");
        add("Node.js", "node\\.?js");
        contextual("Node.js", "node", "JavaScript", "TypeScript", "Express");
        add("Express", "express\\.?js");
        contextual("Express", "express", "Node.js");
        add("NestJS", "nest\\.?js");
        add("React", "react(?!\\s*native)", "react\\.?js");
        add("React Native", "react\\s*native");
        add("Next.js", "next\\.?js");
        add("Angular", "angular");
        add("Vue.js", "vue\\.?js", "vue");
        add("HTML", "html5?");
        add("CSS", "css3?");
        add("Sass", "sass", "scss");
        add("Tailwind CSS", "tailwind(\\s*css)?");
        add("Bootstrap", "bootstrap");
        add("Vite", "vite");
        add("Python", "python");
        add("Django", "django");
        add("Flask", "flask");
        add("FastAPI", "fast\\s*api");
        add("C#", "c#", "csharp", "c\\s*sharp");
        add(".NET", "\\.net(\\s*core)?", "dotnet", "asp\\.net");
        add("PHP", "php");
        add("Laravel", "laravel");
        add("Go", "golang");
        add("Rust", "rust");
        add("Ruby", "ruby");
        add("Ruby on Rails", "rails", "ruby\\s*on\\s*rails");
        add("Delphi", "delphi");
        add("C++", "c\\+\\+");
        add("Flutter", "flutter");
        add("Dart", "dart");
        add("iOS", "ios", "swiftui", "xcode");
        contextual("Swift", "swift", "iOS");
        add("SQL", "sql(?!\\s*server)");
        add("PostgreSQL", "postgre\\s*sql", "postgres");
        add("MySQL", "mysql");
        add("SQL Server", "sql\\s*server", "mssql");
        add("Oracle", "oracle", "pl/sql");
        add("MongoDB", "mongo\\s*db", "mongo");
        add("Redis", "redis");
        add("Docker", "docker");
        add("Kubernetes", "kubernetes", "k8s");
        add("AWS", "aws", "amazon\\s*web\\s*services");
        add("Azure", "azure");
        add("GCP", "gcp", "google\\s*cloud");
        add("Git", "git(?!\\s*(hub|lab))");
        add("GitHub", "github");
        add("GitLab", "gitlab");
        add("CI/CD", "ci\\s*/\\s*cd", "pipelines?\\s*de\\s*ci");
        add("Linux", "linux");
        add("REST", "restful", "rest(?=\\s*(api|apis|,|/|\\)|$))", "apis?\\s*rest(ful)?");
        add("GraphQL", "graphql");
        add("Microsserviços", "micro\\s*servi[cç]os?", "microservices?");
        add("Kafka", "kafka");
        add("RabbitMQ", "rabbit\\s*mq");
        add("JUnit", "junit");
        add("Jest", "jest");
        add("Cypress", "cypress");
        add("Selenium", "selenium");
        add("Power BI", "power\\s*bi");
        add("Redes TCP/IP", "tcp\\s*/\\s*ip");
        add("COBOL", "cobol");
        add("UiPath", "ui\\s*path");
        add("GLPI", "glpi");
        // Scrum é metodologia, mas vaga júnior pede muito e o Rafael tem: conta a favor
        add("Scrum", "scrum");
        // "Go" sozinho só em maiúscula, para não pegar o verbo em inglês
        padroes.put("Go", Pattern.compile(
                "(?i:" + ANTES + "golang" + DEPOIS + ")|(?<![\\p{L}\\p{N}])Go(?![\\p{L}\\p{N}!-])"));
    }

    private void add(String canonica, String... alternativas) {
        padroes.put(canonica, padrao(String.join("|", alternativas)));
    }

    /**
     * Palavra ambígua em português ("spring", "express", "node", "swift"): só conta se o texto também cita
     * alguma das tecnologias companheiras (ex.: "spring" só vira Spring Boot numa vaga que cita Java).
     */
    private void contextual(String canonica, String palavra, String... companheiras) {
        ambiguas.put(canonica, new Ambigua(padrao(palavra), List.of(companheiras)));
    }

    private record Ambigua(Pattern palavra, List<String> companheiras) {}

    private final Map<String, Ambigua> ambiguas = new LinkedHashMap<>();

    private static Pattern padrao(String alternativas) {
        return Pattern.compile(ANTES + "(?:" + alternativas + ")" + DEPOIS,
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /** Tecnologias citadas no texto, na ordem do dicionário. */
    public Set<String> canonicas(String texto) {
        Set<String> achadas = new LinkedHashSet<>();
        if (texto == null) {
            return achadas;
        }
        padroes.forEach((nome, p) -> {
            if (p.matcher(texto).find()) {
                achadas.add(nome);
            }
        });
        boolean mudou = true;
        while (mudou) {
            mudou = false;
            for (var e : ambiguas.entrySet()) {
                Ambigua a = e.getValue();
                if (!achadas.contains(e.getKey()) && a.companheiras().stream().anyMatch(achadas::contains)
                        && a.palavra().matcher(texto).find()) {
                    achadas.add(e.getKey());
                    mudou = true;
                }
            }
        }
        return achadas;
    }

    public Set<String> todas() {
        Set<String> t = new LinkedHashSet<>(padroes.keySet());
        t.addAll(ambiguas.keySet());
        return t;
    }

    /** O nome canônico para um nome escrito no perfil ("Postgres" -> "PostgreSQL"), ou o próprio nome se não conhece. */
    public String canonizar(String nome) {
        for (String c : todas()) {
            if (c.equalsIgnoreCase(nome.strip())) {
                return c;
            }
        }
        Set<String> achadas = canonicas(nome);
        if (achadas.isEmpty()) {
            // palavras ambíguas sozinhas: no perfil, "Spring" quer dizer Spring Boot
            for (var e : ambiguas.entrySet()) {
                if (e.getValue().palavra().matcher(nome).matches()) {
                    return e.getKey();
                }
            }
        }
        return achadas.size() == 1 ? achadas.iterator().next() : nome.strip();
    }

    public boolean conhece(String nome) {
        return todas().stream().anyMatch(c -> c.equalsIgnoreCase(nome.strip()));
    }
}
