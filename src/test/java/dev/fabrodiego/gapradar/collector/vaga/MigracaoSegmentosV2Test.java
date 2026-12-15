package dev.fabrodiego.gapradar.collector.vaga;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class MigracaoSegmentosV2Test {

    @Test
    void reclassificaAsLinhasAntigas() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
                + ";INIT=CREATE SCHEMA IF NOT EXISTS coleta", "sa", "");
        Flyway.configure().dataSource(ds).schemas("coleta").defaultSchema("coleta").target("1").load().migrate();
        var jdbc = JdbcClient.create(ds);
        String[][] linhas = {{"1", "Desenvolvedor Java", "DEV"}, {"2", "Analista de Sistemas", "ANALISTA_SISTEMAS"},
            {"3", "Engenheiro de Dados", "DEV"}, {"4", "Analista de Suporte", "INFRA"}};
        for (String[] l : linhas) {
            jdbc.sql("INSERT INTO coleta.vaga (id, fonte, titulo, url, coletada_em, segmento) VALUES (?,?,?,?,?,?)")
                    .params(l[0], "x", l[1], "https://x/" + l[0], 1L, l[2]).update();
        }
        Flyway.configure().dataSource(ds).schemas("coleta").defaultSchema("coleta").load().migrate();
        var segs = jdbc.sql("SELECT segmento FROM coleta.vaga ORDER BY id").query(String.class).list();
        assertThat(segs).containsExactly("PROGRAMACAO", "PROGRAMACAO", "DADOS", "INFRA");
    }
}
