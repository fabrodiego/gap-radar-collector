package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import org.junit.jupiter.api.Test;

class ImportadorManualTest {

    ImportadorManual imp = new ImportadorManual();

    @Test
    void textoColadoViraVaga() {
        Vaga v = imp.importar("https://www.linkedin.com/jobs/view/123?trk=x",
                "\n  Desenvolvedor Java Júnior\nEmpresa Legal · Florianópolis, SC (Híbrido)\nRequisitos: Java, Spring");
        assertThat(v.fonte()).isEqualTo("linkedin");
        assertThat(v.titulo()).isEqualTo("Desenvolvedor Java Júnior");
        assertThat(v.url()).isEqualTo("https://www.linkedin.com/jobs/view/123?trk=x");
        assertThat(v.descricao()).contains("Requisitos: Java, Spring");
        assertThat(v.modelo()).isEqualTo("hibrido");
        assertThat(v.cidade()).isEqualTo("Florianópolis");
    }

    @Test
    void textoSemUrlGeraIdEstavel() {
        Vaga a = imp.importar(null, "Dev Jr\nRemoto\nJava");
        Vaga b = imp.importar("", "Dev Jr\nRemoto\nJava");
        assertThat(a.id()).isEqualTo(b.id());
        assertThat(a.fonte()).isEqualTo("manual");
        assertThat(a.modelo()).isEqualTo("remoto");
    }

    @Test
    void linkedinSemTextoPedeParaColar() {
        assertThatThrownBy(() -> imp.importar("https://www.linkedin.com/jobs/view/123", null))
                .isInstanceOf(BloqueadoException.class)
                .hasMessageContaining("cole o texto");
    }

    @Test
    void dataDoTextoColadoDoLinkedinEIndeed() {
        java.time.Instant agora = java.time.Instant.parse("2026-11-28T12:00:00Z");
        java.time.Duration dia = java.time.Duration.ofDays(1);
        assertThat(ImportadorManual.publicadaNoTexto("Florianópolis · há 2 semanas · 30 candidaturas", agora))
                .isEqualTo(agora.minus(dia.multipliedBy(14)));
        assertThat(ImportadorManual.publicadaNoTexto("Reanunciado há 3 dias", agora))
                .isEqualTo(agora.minus(dia.multipliedBy(3)));
        assertThat(ImportadorManual.publicadaNoTexto("Publicada há 1 mês", agora))
                .isEqualTo(agora.minus(dia.multipliedBy(30)));
        assertThat(ImportadorManual.publicadaNoTexto("Vaga anunciada há mais de 30 dias", agora))
                .isEqualTo(agora.minus(dia.multipliedBy(30)));
        assertThat(ImportadorManual.publicadaNoTexto("há 5 horas", agora)).isEqualTo(agora);
        assertThat(ImportadorManual.publicadaNoTexto("Postada hoje", agora)).isEqualTo(agora);
        assertThat(ImportadorManual.publicadaNoTexto("Desenvolvedor Java com 2 anos de experiência", agora)).isNull();

        Vaga v = imp.importar("https://www.linkedin.com/jobs/view/9", "Dev Jr\nEmpresa · Remoto · há 1 semana\nJava");
        assertThat(v.publicadaEm()).isNotNull();
    }

    @Test
    void reconheceFonte() {
        assertThat(ImportadorManual.fontePorUrl("https://br.indeed.com/viewjob?jk=1")).isEqualTo("indeed");
        assertThat(ImportadorManual.fontePorUrl("https://empresa.gupy.io/job/abc")).isEqualTo("gupy");
        assertThat(ImportadorManual.fontePorUrl("https://outra.com/vaga")).isEqualTo("manual");
    }
}
