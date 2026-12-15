package dev.fabrodiego.gapradar.collector.tech;

import dev.fabrodiego.gapradar.collector.coleta.Textos;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Separa as tecnologias da vaga em obrigatórias e desejáveis olhando os títulos de seção
 * ("Requisitos:", "Diferenciais", "Benefícios"...). Sem seções, tudo conta como obrigatório e
 * {@link Requisitos#temSecoes()} fica false.
 *
 * <p>Título de seção é uma linha sem marcador de lista que termina em ":" ("Requisitos:"), que começa com
 * "Título: conteúdo", ou que é curta e quase só a palavra-chave ("Diferenciais"). Um item de lista nunca muda
 * a seção; se o item fala em diferencial ("Docker será um diferencial"), só as tecnologias dele viram desejáveis.
 */
@Component
public class ExtratorTech {

    private enum Modo { OBRIGATORIA, DESEJAVEL, IGNORAR }

    private static final Pattern DESEJAVEL = Pattern.compile(
            "\\b(diferenciais|diferencial|desejaveis|desejavel|desejado|desejados|seria (legal|otimo|bom)|"
                    + "sera um diferencial|sera um plus|plus|nice to have|bonus|extras)\\b");
    private static final Pattern OBRIGATORIA = Pattern.compile(
            "\\b(requisitos?|obrigatorios?|o que esperamos|o que voce precisa|precisamos que|qualificacoes|"
                    + "competencias|conhecimentos|responsabilidades|atividades|o que voce vai fazer|stack|tecnologias)\\b");
    private static final Pattern IGNORAR = Pattern.compile(
            "\\b(beneficios|sobre a empresa|sobre nos|quem somos|nossa cultura|etapas do processo|o que oferecemos)\\b");
    private static final Pattern MARCADOR = Pattern.compile("^\\s*([-•*–·]|\\d+[.)])\\s*");
    private static final Pattern COM_DOIS_PONTOS = Pattern.compile("^\\s*([^:]{2,45}):\\s*(.*)$");

    private final DicionarioTech dicionario;

    public ExtratorTech(DicionarioTech dicionario) {
        this.dicionario = dicionario;
    }

    public Requisitos extrair(String descricao) {
        Set<String> obrig = new LinkedHashSet<>();
        Set<String> desej = new LinkedHashSet<>();
        Modo modo = Modo.OBRIGATORIA;
        boolean temSecoes = false;
        for (String linha : (descricao == null ? "" : descricao).split("\\R")) {
            if (linha.isBlank()) {
                continue;
            }
            if (MARCADOR.matcher(linha).find()) {
                if (modo == Modo.IGNORAR) {
                    continue;
                }
                boolean itemDesejavel = DESEJAVEL.matcher(Textos.normalizar(linha)).find();
                (modo == Modo.DESEJAVEL || itemDesejavel ? desej : obrig).addAll(dicionario.canonicas(linha));
                continue;
            }
            String conteudo = linha;
            Modo novo = null;
            Matcher m = COM_DOIS_PONTOS.matcher(linha);
            if (m.matches()) {
                novo = modoDe(Textos.normalizar(m.group(1)));
                if (novo != null) {
                    conteudo = m.group(2);
                }
            } else if (ehTituloCurto(linha)) {
                novo = modoDe(Textos.normalizar(linha));
                if (novo != null) {
                    conteudo = "";
                }
            }
            if (novo != null) {
                modo = novo;
                temSecoes = true;
            }
            if (modo == Modo.IGNORAR) {
                continue;
            }
            (modo == Modo.OBRIGATORIA ? obrig : desej).addAll(dicionario.canonicas(conteudo));
        }
        desej.removeAll(obrig);
        return new Requisitos(new ArrayList<>(obrig), new ArrayList<>(desej), temSecoes);
    }

    /** Linha curta, sem ponto final, com no máximo 5 palavras: "Diferenciais", "O que esperamos de você". */
    private static boolean ehTituloCurto(String linha) {
        String l = linha.strip();
        return l.length() <= 40 && !l.endsWith(".") && l.split("\\s+").length <= 5;
    }

    private static Modo modoDe(String cabecalho) {
        if (DESEJAVEL.matcher(cabecalho).find()) {
            return Modo.DESEJAVEL;
        }
        if (IGNORAR.matcher(cabecalho).find()) {
            return Modo.IGNORAR;
        }
        if (OBRIGATORIA.matcher(cabecalho).find()) {
            return Modo.OBRIGATORIA;
        }
        return null;
    }
}
