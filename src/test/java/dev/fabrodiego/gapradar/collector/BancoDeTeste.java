package dev.fabrodiego.gapradar.collector;

import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** H2 em modo PostgreSQL, novo a cada chamada, com o schema coleta e as migrations aplicadas. */
public final class BancoDeTeste {

    private BancoDeTeste() {}

    public static DataSource novo() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
                + ";INIT=CREATE SCHEMA IF NOT EXISTS coleta", "sa", "");
        Flyway.configure().dataSource(ds).schemas("coleta").defaultSchema("coleta").load().migrate();
        return ds;
    }
}
