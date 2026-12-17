package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Trilha;
import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Regras do design: estágio, júnior e pleno (trainee incluso); remoto no Brasil ou presencial/híbrido na Grande Florianópolis;
 * nada de vaga em inglês ou "remoto" que exige morar em outro lugar.
 */
@Component
public class FiltroVagas {

    public static final List<String> CIDADES = List.of("florianopolis", "sao jose", "palhoca", "biguacu",
            "santo amaro da imperatriz");

    private static final Pattern NIVEL_ACIMA = Pattern.compile(
            "\\b(senior|sr|lead|lider|tech lead|especialista|coordenador|coordenadora|gerente|principal"
                    + "|staff|arquiteto|arquiteta|architect|head|director|manager|mid senior)\\b|\\b(iii|iv)\\s*$|\\s(iii|iv)\\b");
    private static final Pattern NIVEL_JUNIOR = Pattern.compile(
            "\\b(junior|jr|pleno|mid level|estagio|estagiario|estagiaria|trainee|aprendiz|jovem aprendiz|iniciante|entry level|intern"
                    + "|internship|early career|new grad|graduate|associate)\\b");
    private static final Pattern EXIGE_MORAR = Pattern.compile(
            "\\b(residir|morar|residente|residencia|resida|more)\\s+(em|na|no|nas|nos|proximo|proxima|perto)\\s+"
                    + "([^.;,:!?\\n]{1,40})");
    /** O lugar logo depois de "residir em" (até a pontuação) tem que ser um destes, como palavra inteira. */
    private static final Pattern ACEITOS_MORADIA = Pattern.compile(
            "\\b(brasil|qualquer|santa catarina|sc|grande florianopolis|florianopolis|sao jose|palhoca|biguacu"
                    + "|santo amaro da imperatriz)\\b");
    private static final Pattern PALAVRAS_EN = Pattern.compile("\\b(the|and|with|you|your|we|our|will|experience|team)\\b");
    private static final Pattern PALAVRAS_PT = Pattern.compile("\\b(de|com|para|voce|nos|nossa|nosso|experiencia|equipe|uma)\\b");

    /** Anúncio mais velho que isso costuma estar parado ou esquecido aberto. */
    static final java.time.Duration IDADE_MAXIMA = java.time.Duration.ofDays(60);

    /** Palavras de título que indicam vaga de desenvolvimento (ou área vizinha: QA, dados). */
    private static final Pattern AREA_DEV_TITULO = Pattern.compile(
            "\\b(desenvolv\\w*|programad\\w*|programacao|developer|dev|devs|software|front ?end|back ?end"
                    + "|full ?stack|mobile|android|ios|web|qa|testes?|dados|data|sistemas|java|python|php"
                    + "|javascript|typescript|react|angular|node|golang|kotlin|flutter|delphi|cobol|sql|net)\\b");
    private static final Pattern AREA_DEV_DESCRICAO = Pattern.compile(
            "\\b(desenvolvedor\\w*|desenvolvedora\\w*|desenvolvimento de (software|sistemas|aplicacoes)|programacao)\\b");

    public boolean aceita(Vaga v) {
        return recente(v) && areaDev(v) && nivelOk(v) && (gringa(v) || (localOk(v) && !emIngles(v)));
    }

    /** O texto diz que aceita quem está no Brasil (ou em qualquer lugar). */
    private static final Pattern ABERTA_AO_BRASIL = Pattern.compile("\\b(brazil|brasil|latam|latin america"
            + "|america latina|south america|anywhere in the world|work from anywhere|worldwide)\\b");
    /** Remota, mas só para quem pode trabalhar num país específico. */
    private static final Pattern SO_UM_PAIS = Pattern.compile("\\b(authorized|authorization|eligible|legally able|right)"
            + " to work in (the )?(us|u s|usa|united states|uk|united kingdom|canada|eu|europe|european union)\\b"
            + "|\\b(us|usa|u s|uk|eu|canada) only\\b|\\bmust (be based|reside|live) in (the )?(us|usa|united states"
            + "|uk|united kingdom|canada|europe)\\b");

    /**
     * Vaga gringa: remota de outro país, aberta a quem mora no Brasil. Fica numa aba própria e pode estar em inglês.
     * Pelo local ("Remote - LATAM") ou, para remota sem país, pela descrição em inglês que fala do Brasil/LATAM.
     */
    public boolean gringa(Vaga v) {
        String modelo = v.modelo() == null ? "" : v.modelo();
        String desc = Textos.normalizar(v.descricao()).replace('.', ' ');
        if (SO_UM_PAIS.matcher(desc).find()) {
            return false;
        }
        if (modelo.equals("exterior")) {
            return true;
        }
        return modelo.equals("remoto") && emIngles(v) && ABERTA_AO_BRASIL.matcher(desc).find();
    }

    /** Sites com busca solta (Remotar) devolvem vagas de RH, marketing, design: só fica o que é desenvolvimento. */
    boolean areaDev(Vaga v) {
        String titulo = Textos.normalizar(v.titulo()).replaceAll("[()\\[\\]/|,.\\-—]", " ");
        return AREA_DEV_TITULO.matcher(titulo).find() || Trilha.de(v) == Trilha.DEVOPS
                || AREA_DEV_DESCRICAO.matcher(Textos.normalizar(v.descricao())).find();
    }

    private static final Pattern ANO = Pattern.compile("\\b(20\\d{2})\\b");

    boolean recente(Vaga v) {
        if (v.publicadaEm() != null && !v.publicadaEm().isAfter(java.time.Instant.now().minus(IDADE_MAXIMA))) {
            return false;
        }
        // "025/2025 (LAB)- Estágio...": ano passado no título é processo seletivo antigo que ficou no ar
        int anoAtual = java.time.Year.now(java.time.ZoneId.of("America/Sao_Paulo")).getValue();
        Matcher m = ANO.matcher(v.titulo() == null ? "" : v.titulo());
        while (m.find()) {
            if (Integer.parseInt(m.group(1)) < anoAtual) {
                return false;
            }
        }
        return true;
    }

    /**
     * Para sites que listam as vagas sem a descrição (InHire): true quando o nível no título ou o local já bastam para
     * descartar, e o Radar nem precisa buscar o detalhe.
     */
    public boolean descartaPeloAnuncio(Vaga semDescricao) {
        boolean exterior = "exterior".equals(semDescricao.modelo());
        if ((!localOk(semDescricao) && !exterior) || acimaDeJunior(semDescricao.titulo())) {
            return true;
        }
        // Título claramente de outra área ("Analista de Atendimento Jr."): a descrição não muda nada.
        // Sem palavra de outra área ("Q.A Automation Engineer"), a área se decide pela descrição.
        String titulo = Textos.normalizar(semDescricao.titulo()).replaceAll("[()\\[\\]/|,.\\-—]", " ");
        return OUTRA_AREA_TITULO.matcher(titulo).find() && !AREA_DEV_TITULO.matcher(titulo).find();
    }

    private static final Pattern OUTRA_AREA_TITULO = Pattern.compile(
            "\\b(atendimento|comercial|vendas|vendedor\\w*|sdr|bdr|closer|financeir\\w*|contab\\w*|fiscal|juridic\\w*"
                    + "|advogad\\w*|recursos humanos|rh|pessoas e cultura|gente e gestao|departamento pessoal"
                    + "|recrutador\\w*|talent acquisition|marketing|social media|designer|customer success"
                    + "|sucesso do cliente|credito|cobranca|logistic\\w*|compras|administrativ\\w*|aprendiz|motorista"
                    + "|operador\\w*|auxiliar|executiv\\w* de (contas|vendas)|account executive|suprimentos)\\b");

    /** Título pede sênior, liderança... (pleno é aceito). */
    private static boolean acimaDeJunior(String tituloOriginal) {
        String titulo = Textos.normalizar(tituloOriginal).replaceAll("[()\\[\\]/|,.-]", " ");
        return NIVEL_ACIMA.matcher(titulo).find();
    }

    boolean nivelOk(Vaga v) {
        if (acimaDeJunior(v.titulo())) {
            return false;
        }
        String titulo = Textos.normalizar(v.titulo()).replaceAll("[()\\[\\]/|,.-]", " ");
        if (NIVEL_JUNIOR.matcher(titulo).find()) {
            return true;
        }
        // Título sem nível: só passa se a descrição falar em estágio/júnior/pleno e não pedir anos de experiência.
        String desc = Textos.normalizar(v.descricao());
        boolean pedeJunior = NIVEL_JUNIOR.matcher(desc).find();
        boolean pedeMuitosAnos = Pattern.compile("\\b([6-9]|1[0-9])\\+?\\s*(anos|years)").matcher(desc).find();
        return pedeJunior && !pedeMuitosAnos;
    }

    /**
     * Empresas-alvo: a vaga entra de qualquer cidade do Brasil (o nível, a área e a idade continuam valendo). O Mercado
     * Livre quase não tem vaga remota nem em Florianópolis, e é a empresa onde o Diego quer trabalhar.
     */
    static final java.util.Set<String> FONTES_SEM_FILTRO_DE_LOCAL = java.util.Set.of("mercadolivre");

    boolean localOk(Vaga v) {
        if (FONTES_SEM_FILTRO_DE_LOCAL.contains(v.fonte())) {
            return true;
        }
        String modelo = v.modelo() == null ? "" : v.modelo();
        if (modelo.equals("remoto")) {
            return !exigeMorarForaDaRegiao(v.descricao());
        }
        String cidade = Textos.normalizar(v.cidade()).strip();
        return CIDADES.contains(cidade);
    }

    private boolean exigeMorarForaDaRegiao(String descricao) {
        Matcher m = EXIGE_MORAR.matcher(Textos.normalizar(descricao));
        while (m.find()) {
            String[] palavras = m.group(3).strip().split("\\s+");
            String lugar = String.join(" ", java.util.Arrays.copyOf(palavras, Math.min(4, palavras.length)));
            if (!ACEITOS_MORADIA.matcher(lugar).find()) {
                return true;
            }
        }
        return false;
    }

    boolean emIngles(Vaga v) {
        String texto = Textos.normalizar(v.titulo() + " " + v.descricao());
        long en = PALAVRAS_EN.matcher(texto).results().count();
        long pt = PALAVRAS_PT.matcher(texto).results().count();
        return en >= 5 && en > pt;
    }
}
