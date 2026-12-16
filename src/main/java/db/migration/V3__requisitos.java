package db.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Cria coleta.requisito, o arquivo de requisitos das vagas, e preenche com as vagas que já existem.
 * Sem chave estrangeira para coleta.vaga de propósito: o requisito fica guardado mesmo que a vaga um dia seja apagada.
 */
public class V3__requisitos extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        var conn = context.getConnection();
        try (Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE requisito (
                      vaga_id TEXT NOT NULL,
                      skill TEXT NOT NULL,
                      tipo TEXT NOT NULL,
                      segmento TEXT NOT NULL,
                      visto_em BIGINT NOT NULL,
                      encerrada_em BIGINT,
                      PRIMARY KEY (vaga_id, skill, tipo)
                    )""");
            st.execute("CREATE INDEX idx_requisito_visto ON requisito (visto_em)");
            st.execute("CREATE INDEX idx_requisito_segmento_skill ON requisito (segmento, skill)");
        }
        try (Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("""
                        SELECT id, segmento, coletada_em, aberta, encerrada_em, obrigatorias, desejaveis
                        FROM coleta.vaga""");
                PreparedStatement ins = conn.prepareStatement("""
                        INSERT INTO coleta.requisito (vaga_id, skill, tipo, segmento, visto_em, encerrada_em)
                        VALUES (?,?,?,?,?,?)""")) {
            while (rs.next()) {
                long encerrada = rs.getLong("encerrada_em");
                boolean semData = rs.wasNull();
                Long fim = rs.getBoolean("aberta") ? null : semData ? rs.getLong("coletada_em") : encerrada;
                var vistas = new java.util.HashSet<String>();
                for (String[] par : new String[][] {{"OBRIGATORIA", rs.getString("obrigatorias")},
                        {"DESEJAVEL", rs.getString("desejaveis")}}) {
                    if (par[1] == null || par[1].isBlank()) {
                        continue;
                    }
                    for (String s : par[1].split("\\|")) {
                        String skill = s.strip();
                        if (skill.isEmpty() || !vistas.add(par[0] + "|" + skill)) {
                            continue;
                        }
                        ins.setString(1, rs.getString("id"));
                        ins.setString(2, skill);
                        ins.setString(3, par[0]);
                        ins.setString(4, rs.getString("segmento"));
                        ins.setLong(5, rs.getLong("coletada_em"));
                        if (fim == null) {
                            ins.setNull(6, java.sql.Types.BIGINT);
                        } else {
                            ins.setLong(6, fim);
                        }
                        ins.addBatch();
                    }
                }
            }
            ins.executeBatch();
        }
    }
}
