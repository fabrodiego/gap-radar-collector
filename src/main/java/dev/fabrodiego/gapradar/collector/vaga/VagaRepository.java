package dev.fabrodiego.gapradar.collector.vaga;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Grava em coleta.vaga e arquiva os requisitos em coleta.requisito. Nunca apaga: vaga que saiu do ar fica com
 * aberta=false e os requisitos dela ficam guardados com encerrada_em, para o histórico do que o mercado pede.
 */
@Repository
public class VagaRepository {

    private static final String SEP = "|";

    private final JdbcClient jdbc;

    public VagaRepository(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
    }

    /**
     * Upsert pela chave. Mesmo id: atualiza o conteúdo (e reabre a vaga, já que ela voltou a aparecer).
     * Outro id com a mesma empresa e cargo (veio de outro site): só guarda o link em tambem_em.
     *
     * @return true se a vaga era nova e foi gravada.
     */
    public boolean salvar(Vaga v) {
        String chave = chaveOuVazia(v);
        String segmento = SegmentoClassifier.classificar(v.titulo(), v.descricao()).name();
        int n = jdbc.sql("""
                UPDATE coleta.vaga SET titulo=?, empresa=?, cidade=?, uf=?, modelo=?, descricao=?, obrigatorias=?,
                  desejaveis=?, segmento=?, chave=?, aberta=TRUE, encerrada_em=NULL WHERE id=?""")
                .params(v.titulo(), v.empresa(), v.cidade(), v.uf(), v.modelo(), v.descricao(),
                        juntar(v.obrigatorias()), juntar(v.desejaveis()), segmento, chave, v.id())
                .update();
        if (n > 0) {
            arquivarRequisitos(v, segmento);
            return false;
        }
        Optional<Vaga> outra = parecida(v);
        if (outra.isPresent()) {
            adicionarOutroSite(outra.get().id(), v.fonte(), v.url());
            return false;
        }
        jdbc.sql("""
                INSERT INTO coleta.vaga (id, fonte, titulo, empresa, cidade, uf, modelo, url, descricao,
                  publicada_em, coletada_em, obrigatorias, desejaveis, segmento, chave, aberta)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,TRUE)""")
                .params(v.id(), v.fonte(), v.titulo(), v.empresa(), v.cidade(), v.uf(), v.modelo(), v.url(),
                        v.descricao(), millis(v.publicadaEm()), millis(v.coletadaEm()), juntar(v.obrigatorias()),
                        juntar(v.desejaveis()), segmento, chave)
                .update();
        arquivarRequisitos(v, segmento);
        return true;
    }

    /**
     * Guarda cada requisito da vaga uma vez só (vaga, skill, tipo). Requisito que some numa edição da vaga continua
     * no arquivo: ele foi pedido. A vaga voltou a aparecer, então os requisitos dela voltam a contar como abertos.
     */
    private void arquivarRequisitos(Vaga v, String segmento) {
        long visto = v.coletadaEm() == null ? System.currentTimeMillis() : v.coletadaEm().toEpochMilli();
        inserirRequisitos(v.id(), v.obrigatorias(), "OBRIGATORIA", segmento, visto);
        inserirRequisitos(v.id(), v.desejaveis(), "DESEJAVEL", segmento, visto);
        jdbc.sql("UPDATE coleta.requisito SET segmento=?, encerrada_em=NULL WHERE vaga_id=?")
                .params(segmento, v.id()).update();
    }

    private void inserirRequisitos(String vagaId, List<String> skills, String tipo, String segmento, long visto) {
        for (String s : new java.util.LinkedHashSet<>(skills)) {
            String skill = s == null ? "" : s.strip();
            if (skill.isEmpty()) {
                continue;
            }
            jdbc.sql("""
                    INSERT INTO coleta.requisito (vaga_id, skill, tipo, segmento, visto_em)
                    VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING""")
                    .params(vagaId, skill, tipo, segmento, visto).update();
        }
    }

    /** Requisitos arquivados de uma vaga (para teste e conferência). */
    public List<Requisito> requisitos(String vagaId) {
        return jdbc.sql("""
                SELECT skill, tipo, segmento, visto_em, encerrada_em FROM coleta.requisito
                WHERE vaga_id=? ORDER BY tipo, skill""").param(vagaId)
                .query((rs, i) -> {
                    long fim = rs.getLong("encerrada_em");
                    boolean aberto = rs.wasNull();
                    return new Requisito(rs.getString("skill"), rs.getString("tipo"), rs.getString("segmento"),
                            Instant.ofEpochMilli(rs.getLong("visto_em")), aberto ? null : Instant.ofEpochMilli(fim));
                }).list();
    }

    public record Requisito(String skill, String tipo, String segmento, Instant vistoEm, Instant encerradaEm) {}

    public Optional<Vaga> buscar(String id) {
        return jdbc.sql("SELECT * FROM coleta.vaga WHERE id=?").param(id).query(this::mapear).optional();
    }

    public boolean aberta(String id) {
        return jdbc.sql("SELECT aberta FROM coleta.vaga WHERE id=?").param(id).query(Boolean.class).optional()
                .orElse(false);
    }

    public String segmento(String id) {
        return jdbc.sql("SELECT segmento FROM coleta.vaga WHERE id=?").param(id).query(String.class).single();
    }

    public String tambemEm(String id) {
        return jdbc.sql("SELECT tambem_em FROM coleta.vaga WHERE id=?").param(id).query(String.class).optional()
                .orElse(null);
    }

    /** Outra vaga já gravada com a mesma empresa e cargo. */
    public Optional<Vaga> parecida(Vaga v) {
        String chave = ChaveVaga.de(v.empresa(), v.titulo());
        if (chave == null) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT * FROM coleta.vaga WHERE chave=? AND id<>? ORDER BY coletada_em LIMIT 1")
                .params(chave, v.id()).query(this::mapear).optional();
    }

    /** Vagas abertas não conferidas desde {@code antesDe}: as nunca conferidas primeiro, depois as mais antigas. */
    public List<Vaga> abertasParaConferir(Instant antesDe, int limite) {
        return jdbc.sql("""
                SELECT * FROM coleta.vaga WHERE aberta=TRUE AND (conferida_em IS NULL OR conferida_em < ?)
                ORDER BY COALESCE(conferida_em, 0), coletada_em LIMIT ?""")
                .params(antesDe.toEpochMilli(), limite).query(this::mapear).list();
    }

    public void marcarConferida(String id, Instant quando) {
        jdbc.sql("UPDATE coleta.vaga SET conferida_em=? WHERE id=?").params(quando.toEpochMilli(), id).update();
    }

    /** A vaga saiu do ar: fica na tabela, só marcada como fechada, e os requisitos dela vão para o arquivo. */
    public void encerrar(String id, Instant quando) {
        jdbc.sql("UPDATE coleta.vaga SET aberta=FALSE, encerrada_em=? WHERE id=? AND aberta=TRUE")
                .params(quando.toEpochMilli(), id).update();
        jdbc.sql("UPDATE coleta.requisito SET encerrada_em=? WHERE vaga_id=? AND encerrada_em IS NULL")
                .params(quando.toEpochMilli(), id).update();
    }

    private void adicionarOutroSite(String id, String fonte, String url) {
        String atual = jdbc.sql("SELECT COALESCE(tambem_em, '') FROM coleta.vaga WHERE id=?").param(id)
                .query(String.class).single();
        String propria = jdbc.sql("SELECT url FROM coleta.vaga WHERE id=?").param(id).query(String.class).single();
        if (url == null || url.equals(propria) || atual.contains(url)) {
            return;
        }
        String linha = fonte + " " + url;
        jdbc.sql("UPDATE coleta.vaga SET tambem_em=? WHERE id=?")
                .params(atual.isBlank() ? linha : atual + "\n" + linha, id).update();
    }

    private Vaga mapear(ResultSet rs, int i) throws SQLException {
        long pub = rs.getLong("publicada_em");
        boolean pubNull = rs.wasNull();
        return new Vaga(rs.getString("id"), rs.getString("fonte"), rs.getString("titulo"), rs.getString("empresa"),
                rs.getString("cidade"), rs.getString("uf"), rs.getString("modelo"), rs.getString("url"),
                rs.getString("descricao"), pubNull ? null : Instant.ofEpochMilli(pub),
                Instant.ofEpochMilli(rs.getLong("coletada_em")), separar(rs.getString("obrigatorias")),
                separar(rs.getString("desejaveis")));
    }

    private static String chaveOuVazia(Vaga v) {
        String c = ChaveVaga.de(v.empresa(), v.titulo());
        return c == null ? "" : c;
    }

    private static Long millis(Instant i) {
        return i == null ? null : i.toEpochMilli();
    }

    private static String juntar(List<String> l) {
        return String.join(SEP, l);
    }

    private static List<String> separar(String s) {
        if (s == null || s.isBlank()) {
            return List.of();
        }
        return Arrays.asList(s.split("\\" + SEP));
    }
}
