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

/** Grava em coleta.vaga. Nunca apaga: vaga que saiu do ar fica com aberta=false. */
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
        return true;
    }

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

    /** A vaga saiu do ar: fica na tabela, só marcada como fechada. */
    public void encerrar(String id, Instant quando) {
        jdbc.sql("UPDATE coleta.vaga SET aberta=FALSE, encerrada_em=? WHERE id=? AND aberta=TRUE")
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
