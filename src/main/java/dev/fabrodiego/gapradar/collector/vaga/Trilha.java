package dev.fabrodiego.gapradar.collector.vaga;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A "trilha" de uma vaga: desenvolvimento (inclui QA e dados) ou DevOps/infraestrutura. A tela mostra uma trilha por
 * vez, e o aviso no celular só fala da trilha DEV, para as duas não se misturarem. Sai do título da vaga.
 */
public enum Trilha {
    DEV,
    DEVOPS;

    /** Sempre DevOps: o título diz. */
    private static final Pattern DEVOPS_EXPLICITO = Pattern.compile("\\b(dev ?ops|dev ?sec ?ops|sre|site reliability)\\b");
    /** Infraestrutura e plataforma. */
    private static final Pattern INFRA = Pattern.compile("\\b(sysadmin|infraestrutura|infra|observabilidade"
            + "|engenheir\\w* de plataforma|platform engineer\\w*"
            + "|administrador\\w* de (sistemas|redes|servidores)|administrador\\w* linux)\\b");
    /** Nuvem: só conta quando o título não é de desenvolvimento ("Desenvolvedor Java (AWS)" segue em DEV). */
    private static final Pattern NUVEM = Pattern.compile("\\b(cloud|nuvem|aws|azure|gcp|kubernetes|k8s|terraform)\\b");
    private static final Pattern PALAVRA_DEV = Pattern.compile("\\b(desenvolv\\w*|developer|dev|programad\\w*|software"
            + "|full ?stack|back ?end|front ?end|dados|data)\\b");
    /** Ele quer sair do suporte: helpdesk e atendimento técnico não são trilha de infraestrutura. */
    private static final Pattern SUPORTE = Pattern.compile("\\b(suporte|help ?desk|service ?desk|atendimento|n1)\\b");

    public static Trilha de(Vaga v) {
        return de(v.titulo());
    }

    public static Trilha de(String titulo) {
        return ehInfra(titulo) ? DEVOPS : DEV;
    }

    public static boolean ehInfra(String titulo) {
        String t = normalizar(titulo);
        if (DEVOPS_EXPLICITO.matcher(t).find()) {
            return true;
        }
        if (SUPORTE.matcher(t).find()) {
            return false;
        }
        return INFRA.matcher(t).find() || NUVEM.matcher(t).find() && !PALAVRA_DEV.matcher(t).find();
    }

    /** Valor que vai para a tela: "dev" ou "devops". */
    public String chave() {
        return name().toLowerCase(Locale.ROOT);
    }

    private static String normalizar(String s) {
        String sem = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sem.toLowerCase(Locale.ROOT).replaceAll("[()\\[\\]/|,.\\-—]", " ");
    }
}
