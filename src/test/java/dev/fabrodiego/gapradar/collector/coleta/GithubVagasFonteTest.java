package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class GithubVagasFonteTest {

    @Test
    void converteIssuesEmVagasEIgnoraPullRequests() throws Exception {
        String json = Files.readString(Path.of("src/test/resources/github-vagas.json"));
        List<Vaga> vagas = GithubVagasFonte.converter(json, "soujava/vagas-java");

        assertThat(vagas).hasSize(4); // a 5ª é um pull request de dependências
        Vaga v = vagas.get(0);
        assertThat(v.fonte()).isEqualTo("github");
        assertThat(v.titulo()).startsWith("[Remoto] Desenvolvedor Java Pleno");
        assertThat(v.modelo()).isEqualTo("remoto");
        assertThat(v.url()).startsWith("https://github.com/soujava/vagas-java/issues/");
        assertThat(v.publicadaEm()).isNotNull();
        assertThat(v.descricao()).contains("Etiquetas: ").contains("Pleno");
    }

    @Test
    void modeloEEmpresaSaemDoTituloEDasEtiquetas() {
        String json = """
                [{"html_url":"https://github.com/backend-br/vagas/issues/1",
                  "title":"[Florianópolis] Desenvolvedor Java Júnior @ Empresa Legal",
                  "body":"## Requisitos\\n- Java\\n- Spring Boot\\n\\nTrabalho híbrido em Florianópolis.",
                  "created_at":"2026-11-20T10:00:00Z",
                  "labels":[{"name":"Júnior"},{"name":"Híbrido"}]}]
                """;
        Vaga v = GithubVagasFonte.converter(json, "backend-br/vagas").get(0);
        assertThat(v.modelo()).isEqualTo("hibrido");
        assertThat(v.cidade()).isEqualTo("Florianópolis");
        assertThat(v.empresa()).isEqualTo("Empresa Legal");
        assertThat(v.descricao()).contains("Requisitos").contains("- Spring Boot").doesNotContain("##");
    }
}
