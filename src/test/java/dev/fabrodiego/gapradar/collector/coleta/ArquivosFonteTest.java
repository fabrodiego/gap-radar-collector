package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArquivosFonteTest {

    @TempDir
    Path home;

    Path entrada() throws Exception {
        return Files.createDirectories(home.resolve("dados/entrada"));
    }

    @Test
    void semArquivosNaPastaFicaDesligada() throws Exception {
        ArquivosFonte f = new ArquivosFonte(home.toString());
        assertThat(f.ativa()).isFalse();
        entrada();
        assertThat(f.ativa()).isFalse();
        Files.writeString(entrada().resolve("leia.txt"), "x");
        assertThat(f.ativa()).isFalse();
    }

    @Test
    void lePorNomesEmInglesIgnoraVagasFalsasEGuardaOArquivoLido() throws Exception {
        Files.writeString(entrada().resolve("linkedin.json"), """
                {"metadata": {"count": 3}, "jobs": [
                  {"id": "4012", "title": "Desenvolvedor Java Júnior", "company": "Acme",
                   "location": "Florianópolis, SC (Híbrido)", "listDate": "2026-11-28",
                   "link": "https://br.linkedin.com/jobs/view/dev-java-4012?refId=abc&trackingId=xyz"},
                  {"id": "mock-1001", "title": "Software Engineer", "company": "TechCorp",
                   "location": "Remote", "link": "https://www.linkedin.com/jobs/view/mock-1001"},
                  {"title": "Sem link", "company": "X"}
                ]}
                """);
        ArquivosFonte f = new ArquivosFonte(home.toString());
        assertThat(f.ativa()).isTrue();

        List<Vaga> v = f.buscar();

        assertThat(v).hasSize(1);
        Vaga vaga = v.get(0);
        assertThat(vaga.fonte()).isEqualTo("linkedin");
        assertThat(vaga.titulo()).isEqualTo("Desenvolvedor Java Júnior");
        assertThat(vaga.empresa()).isEqualTo("Acme");
        assertThat(vaga.url()).isEqualTo("https://br.linkedin.com/jobs/view/dev-java-4012");
        assertThat(vaga.modelo()).isEqualTo("hibrido");
        assertThat(vaga.cidade()).isEqualTo("Florianópolis");
        assertThat(vaga.uf()).isEqualTo("SC");
        assertThat(vaga.publicadaEm()).isNotNull();

        assertThat(f.ativa()).isFalse();
        assertThat(Files.list(entrada().resolve("lidos"))).hasSize(1);
    }

    @Test
    void leOArquivoDoJobSpyDoIndeed() throws Exception {
        // pandas grava job_url e date_posted; campos que não existem no Indeed vêm null
        Files.writeString(entrada().resolve("indeed.json"), """
                [{"id": "in-4f99", "site": "indeed", "title": "Desenvolvedor Backend Java Júnior",
                  "company": "FCamara", "location": "Florianópolis, SC, BR", "date_posted": "2026-12-01",
                  "job_url": "https://br.indeed.com/viewjob?jk=4e69f254a676b746", "description": "Java e Spring Boot",
                  "is_remote": false, "min_amount": null},
                 {"id": "in-0001", "site": "indeed", "title": "Sem link", "job_url": null}]
                """);

        List<Vaga> v = new ArquivosFonte(home.toString()).buscar();

        assertThat(v).singleElement().satisfies(vaga -> {
            assertThat(vaga.fonte()).isEqualTo("indeed");
            assertThat(vaga.url()).isEqualTo("https://br.indeed.com/viewjob?jk=4e69f254a676b746");
            assertThat(vaga.empresa()).isEqualTo("FCamara");
            assertThat(vaga.cidade()).isEqualTo("Florianópolis");
            assertThat(vaga.publicadaEm()).isNotNull();
        });
    }

    @Test
    void lePorNomesEmPortuguesNumaListaSimples() throws Exception {
        Files.writeString(entrada().resolve("outra.json"), """
                [{"titulo": "Estágio Back-end", "empresa": "Beta", "local": "Remoto",
                  "url": "https://beta.com/vagas/9?utm_source=x", "descricao": "Java e SQL"}]
                """);
        List<Vaga> v = new ArquivosFonte(home.toString()).buscar();
        assertThat(v).singleElement().satisfies(vaga -> {
            assertThat(vaga.fonte()).isEqualTo("arquivo");
            assertThat(vaga.url()).isEqualTo("https://beta.com/vagas/9?utm_source=x");
            assertThat(vaga.modelo()).isEqualTo("remoto");
            assertThat(vaga.descricao()).isEqualTo("Java e SQL");
        });
    }

    @Test
    void aceitaArquivoComBomGravadoPeloPowerShell() throws Exception {
        Files.writeString(entrada().resolve("ps.json"),
                "﻿{\"jobs\": [{\"title\": \"Dev Jr\", \"company\": \"C\", \"link\": \"https://c.com/1\"}]}");
        assertThat(new ArquivosFonte(home.toString()).buscar()).hasSize(1);
    }

    @Test
    void arquivoQuebradoFicaNaPastaComAvisoEOsOutrosEntram() throws Exception {
        Files.writeString(entrada().resolve("a-quebrado.json"), "{ isto não é json");
        Files.writeString(entrada().resolve("b-bom.json"),
                "[{\"title\": \"Dev Jr\", \"company\": \"C\", \"link\": \"https://c.com/1\"}]");
        ArquivosFonte f = new ArquivosFonte(home.toString());
        assertThat(f.buscar()).hasSize(1);
        assertThat(entrada().resolve("a-quebrado.json.erro")).exists();
        assertThat(f.ativa()).isFalse();
    }
}
