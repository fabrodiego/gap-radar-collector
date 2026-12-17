package dev.fabrodiego.gapradar.collector.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.fabrodiego.gapradar.collector.coleta.FonteVagas;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class InternoControllerTest {

    static final CountDownLatch LIBERAR = new CountDownLatch(1);

    @TestConfiguration
    static class Fontes {
        /** Fonte que fica presa até o teste liberar: mantém o ciclo "rodando". */
        @Bean
        FonteVagas fontePresa() {
            return new FonteVagas() {
                public String nome() {
                    return "presa";
                }

                public List<dev.fabrodiego.gapradar.collector.vaga.Vaga> buscar() throws InterruptedException {
                    LIBERAR.await();
                    return List.of();
                }
            };
        }
    }

    @Autowired MockMvc mvc;

    @Test
    void semTokenOuComTokenErradoDa401() throws Exception {
        mvc.perform(post("/internal/coletar")).andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/coletar").header("X-Collector-Token", "errado")).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/execucoes/ultima")).andExpect(status().isUnauthorized());
    }

    @Test
    void healthEhLivre() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void importaVagaColada() throws Exception {
        mvc.perform(post("/internal/importar").header("X-Collector-Token", "token-de-teste")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"texto\":\"Desenvolvedor Java Junior\\nEmpresa: Acme\\nJava e Spring\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isNotEmpty());
        mvc.perform(post("/internal/importar").header("X-Collector-Token", "token-de-teste")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
    }

    @Test
    void segundaColetaComUmaRodandoDa409() throws Exception {
        try {
            mvc.perform(post("/internal/coletar").header("X-Collector-Token", "token-de-teste"))
                    .andExpect(status().isAccepted()).andExpect(jsonPath("$.execucaoId").isNumber());
            mvc.perform(post("/internal/coletar").header("X-Collector-Token", "token-de-teste"))
                    .andExpect(status().isConflict());
            mvc.perform(get("/internal/execucoes/ultima").header("X-Collector-Token", "token-de-teste"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.rodando").value(true))
                    .andExpect(jsonPath("$.origem").value("MANUAL"))
                    .andExpect(jsonPath("$.proximaEm").isNumber());
        } finally {
            LIBERAR.countDown();
        }
    }
}
