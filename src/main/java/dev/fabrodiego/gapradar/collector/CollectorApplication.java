package dev.fabrodiego.gapradar.collector;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Serviço que coleta vagas de TI e grava no schema coleta. */
@SpringBootApplication
@EnableScheduling
public class CollectorApplication {

    public static void main(String[] args) {
        SpringApplication.run(CollectorApplication.class, args);
    }

    /** Uma thread só: o ciclo de coleta nunca roda em paralelo. */
    @Bean(destroyMethod = "shutdown")
    java.util.concurrent.ExecutorService coletaExecutor() {
        return Executors.newSingleThreadExecutor(r -> new Thread(r, "coleta"));
    }
}
