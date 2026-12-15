package dev.fabrodiego.gapradar.collector.coleta;

import java.text.Normalizer;
import java.util.Locale;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Utilitários de texto compartilhados pela coleta. */
public final class Textos {

    private Textos() {}

    /** Minúsculas e sem acentos, para comparar palavras. */
    public static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** HTML de descrição de vaga para texto, preservando quebras de linha entre blocos e itens de lista. */
    public static String htmlParaTexto(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Document doc = Jsoup.parse(html);
        for (Element e : doc.select("br")) {
            e.after("\n");
        }
        for (Element e : doc.select("p, div, li, h1, h2, h3, h4, h5, h6, ul, ol")) {
            e.prepend("\n");
            e.append("\n");
        }
        for (Element e : doc.select("li")) {
            e.prepend("- ");
        }
        String texto = doc.wholeText().replace(' ', ' ');
        return texto.replaceAll("[ \\t]+", " ").replaceAll(" *\\n *", "\n")
                // o "- " do item fica antes da quebra que abre o bloco do item: junta com o texto dele
                .replaceAll("(?m)^-\\n+", "- ")
                .replaceAll("\\n{3,}", "\n\n").strip();
    }
}
