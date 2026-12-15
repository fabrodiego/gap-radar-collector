package db.migration;

import dev.fabrodiego.gapradar.collector.vaga.SegmentoClassifier;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Reclassifica todas as vagas com os segmentos v2 (DEV e ANALISTA_SISTEMAS deixam de existir). */
public class V2__segmentos_v2 extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        var conn = context.getConnection();
        try (Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT id, titulo, descricao FROM coleta.vaga");
                PreparedStatement up = conn.prepareStatement("UPDATE coleta.vaga SET segmento=? WHERE id=?")) {
            while (rs.next()) {
                up.setString(1, SegmentoClassifier.classificar(rs.getString("titulo"), rs.getString("descricao")).name());
                up.setString(2, rs.getString("id"));
                up.addBatch();
            }
            up.executeBatch();
        }
    }
}
