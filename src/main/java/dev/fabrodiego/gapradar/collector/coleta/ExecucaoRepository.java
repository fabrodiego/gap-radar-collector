package dev.fabrodiego.gapradar.collector.coleta;

import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** Registra cada ciclo em coleta.execucao. */
@Repository
public class ExecucaoRepository {

    private final JdbcClient jdbc;

    public ExecucaoRepository(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
    }

    public long iniciar(String origem, long inicio) {
        var chave = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO coleta.execucao (inicio, origem) VALUES (?,?)").params(inicio, origem)
                .update(chave, "id");
        return ((Number) chave.getKeys().get("id")).longValue();
    }

    public void finalizar(long id, long fim, int novas, int verificadas, int encerradas, String erros) {
        jdbc.sql("UPDATE coleta.execucao SET fim=?, novas=?, verificadas=?, encerradas=?, erros=? WHERE id=?")
                .params(fim, novas, verificadas, encerradas, erros, id).update();
    }

    /** Execuções que ficaram sem fim (o serviço caiu no meio): fecha para não parecerem rodando. */
    public int fecharOrfas(long agora) {
        return jdbc.sql("UPDATE coleta.execucao SET fim=?, erros='interrompida' WHERE fim IS NULL").param(agora)
                .update();
    }

    public Optional<Execucao> ultima() {
        return jdbc.sql("SELECT * FROM coleta.execucao ORDER BY id DESC LIMIT 1").query((rs, n) -> {
            long fim = rs.getLong("fim");
            Long fimOuNull = rs.wasNull() ? null : fim;
            return new Execucao(rs.getLong("id"), rs.getLong("inicio"), fimOuNull, rs.getString("origem"),
                    inteiro(rs, "novas"), inteiro(rs, "verificadas"), inteiro(rs, "encerradas"),
                    rs.getString("erros"));
        }).optional();
    }

    private static Integer inteiro(java.sql.ResultSet rs, String coluna) throws java.sql.SQLException {
        int v = rs.getInt(coluna);
        return rs.wasNull() ? null : v;
    }
}
