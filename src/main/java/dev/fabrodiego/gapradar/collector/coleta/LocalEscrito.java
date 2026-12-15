package dev.fabrodiego.gapradar.collector.coleta;

import java.util.regex.Pattern;

/**
 * Local escrito à mão pela empresa ("Remoto", "São Paulo/SP", "Florianópolis - SC (Híbrido)", "Brasil"), como vem do
 * Greenhouse e do Lever, separado em modelo, cidade e UF para o filtro de local.
 */
record LocalEscrito(String modelo, String cidade, String uf) {

    private static final Pattern REMOTO = Pattern.compile("\\b(remot\\w*|home ?office|anywhere|teletrabalho)\\b");
    private static final Pattern HIBRIDO = Pattern.compile("\\b(hibrid\\w*|hybrid)\\b");
    /** Remoto, mas de outro país: o filtro não deve tratar como remoto no Brasil. */
    private static final Pattern OUTRO_PAIS = Pattern.compile("\\b(us|usa|united states|canada|mexico|colombia"
            + "|argentina|chile|peru|uruguay|uruguai|portugal|spain|espanha|europe|europa|uk|united kingdom"
            + "|germany|india|apac|north america|emea)\\b");
    private static final Pattern SO_PAIS = Pattern.compile("^(brasil|brazil|br)$");
    /** Região que inclui o Brasil: vaga remota de fora que aceita quem mora aqui ("vaga gringa"). */
    static final Pattern REGIAO_ABERTA = Pattern.compile("\\b(latam|latin america|america latina|americas"
            + "|south america|america do sul|anywhere|worldwide|global)\\b");

    static LocalEscrito de(String texto) {
        String original = texto == null ? "" : texto.strip();
        String n = Textos.normalizar(original);
        if (SO_PAIS.matcher(n).matches()) {
            return new LocalEscrito("remoto", "", "");
        }
        if (REGIAO_ABERTA.matcher(n).find()) {
            return new LocalEscrito("exterior", "", "");
        }
        if (REMOTO.matcher(n).find()) {
            return OUTRO_PAIS.matcher(n).find() ? new LocalEscrito("presencial", original, "")
                    : new LocalEscrito("remoto", "", "");
        }
        String modelo = HIBRIDO.matcher(n).find() ? "hibrido" : "presencial";
        String limpo = original.replaceAll("(?i)\\(?\\s*(h[ií]brid\\w*|hybrid)\\s*\\)?", " ").strip();
        String[] partes = limpo.split("\\s*[/,|;(]\\s*|\\s+-\\s+");
        String cidade = partes.length > 0 ? partes[0].strip() : "";
        String uf = partes.length > 1 && partes[1].strip().matches("[A-Za-z]{2}") ? partes[1].strip().toUpperCase() : "";
        return new LocalEscrito(modelo, cidade, uf);
    }
}
