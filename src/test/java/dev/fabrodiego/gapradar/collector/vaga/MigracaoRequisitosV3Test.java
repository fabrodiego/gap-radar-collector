package dev.fabrodiego.gapradar.collector.vaga;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class MigracaoRequisitosV3Test {

    @Test
    void arquivaOsRequisitosDasVagasQueJaExistem() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
                + ";INIT=CREATE SCHEMA IF NOT EXISTS coleta", "sa", "");
        Flyway.configure().dataSource(ds).schemas("coleta").defaultSchema("coleta").target("2").load().migrate();
        var jdbc = JdbcClient.create(ds);
        jdbc.sql("""
                INSERT INTO coleta.vaga (id, fonte, titulo, url, coletada_em, segmento, obrigatorias, desejaveis,
                  aberta, encerrada_em) VALUES (?,?,?,?,?,?,?,?,?,?)""")
                .params("a", "x", "Dev Java", "https://x/a", 100L, "PROGRAMACAO", "Java|Spring", "Docker", true, null)
                .update();
        jdbc.sql("""
                INSERT INTO coleta.vaga (id, fonte, titulo, url, coletada_em, segmento, obrigatorias, desejaveis,
                  aberta, encerrada_em) VALUES (?,?,?,?,?,?,?,?,?,?)""")
                .params("b", "x", "Eng Dados", "https://x/b", 200L, "DADOS", "SQL", "", false, 500L).update();
        jdbc.sql("""
                INSERT INTO coleta.vaga (id, fonte, titulo, url, coletada_em, segmento, obrigatorias, aberta)
                VALUES (?,?,?,?,?,?,?,?)""")
                .params("c", "x", "QA", "https://x/c", 300L, "QA", "Cypress", false).update();
        Flyway.configure().dataSource(ds).schemas("coleta").defaultSchema("coleta").load().migrate();

        var linhas = jdbc.sql("""
                SELECT vaga_id || ':' || skill || ':' || tipo || ':' || segmento || ':' || visto_em || ':'
                  || COALESCE(CAST(encerrada_em AS VARCHAR), '-') FROM coleta.requisito ORDER BY vaga_id, skill""")
                .query(String.class).list();
        assertThat(linhas).containsExactly(
                "a:Docker:DESEJAVEL:PROGRAMACAO:100:-",
                "a:Java:OBRIGATORIA:PROGRAMACAO:100:-",
                "a:Spring:OBRIGATORIA:PROGRAMACAO:100:-",
                "b:SQL:OBRIGATORIA:DADOS:200:500",
                "c:Cypress:OBRIGATORIA:QA:300:300");
    }
}
