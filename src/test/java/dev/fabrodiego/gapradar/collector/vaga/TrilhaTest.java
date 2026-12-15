package dev.fabrodiego.gapradar.collector.vaga;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TrilhaTest {

    @Test
    void tituloDeDevopsEInfraVaiParaATrilhaDevops() {
        for (String titulo : new String[] {"DevOps Júnior", "Estágio em DevOps", "Analista DevOps Jr",
                "SRE Júnior", "Site Reliability Engineer Jr", "Analista de Infraestrutura Júnior",
                "Estágio em Infraestrutura de TI", "Analista de Infra Jr", "Administrador de Sistemas Linux Júnior",
                "Sysadmin Jr", "Analista Cloud Júnior", "Estágio em Cloud (AWS)", "Engenheiro de Plataforma Jr",
                "DevSecOps Jr", "Analista de Observabilidade Jr"}) {
            assertThat(Trilha.de(titulo)).as(titulo).isEqualTo(Trilha.DEVOPS);
        }
    }

    @Test
    void tituloDeDesenvolvimentoQualidadeEDadosFicaNaTrilhaDev() {
        for (String titulo : new String[] {"Desenvolvedor Java Júnior", "Dev Backend Jr", "Estágio em Desenvolvimento",
                "Analista de QA Júnior", "Analista de Dados Júnior", "Full Stack Júnior"}) {
            assertThat(Trilha.de(titulo)).as(titulo).isEqualTo(Trilha.DEV);
        }
    }

    @Test
    void desenvolvedorQueCitaCloudContinuaSendoDev() {
        assertThat(Trilha.de("Desenvolvedor Java Júnior (AWS)")).isEqualTo(Trilha.DEV);
        assertThat(Trilha.de("Backend Developer Jr - Cloud")).isEqualTo(Trilha.DEV);
        assertThat(Trilha.de("Software Engineer Jr (Azure)")).isEqualTo(Trilha.DEV);
    }

    @Test
    void engenhariaEAnaliseDeDadosNaNuvemContinuaNaTrilhaDev() {
        assertThat(Trilha.de("Engenheiro de Dados AWS [Banco de Talentos]")).isEqualTo(Trilha.DEV);
        assertThat(Trilha.de("Engenheiro de Dados Azure Júnior - Remoto")).isEqualTo(Trilha.DEV);
        assertThat(Trilha.de("Data Engineer Jr (GCP)")).isEqualTo(Trilha.DEV);
    }

    @Test
    void devopsNoTituloGanhaMesmoComPalavraDeDesenvolvimento() {
        assertThat(Trilha.de("Desenvolvedor DevOps Júnior")).isEqualTo(Trilha.DEVOPS);
    }

    @Test
    void suporteEHelpdeskNaoViramInfra() {
        assertThat(Trilha.ehInfra("Analista de Suporte de Infraestrutura N1")).isFalse();
        assertThat(Trilha.ehInfra("Técnico de Help Desk")).isFalse();
        assertThat(Trilha.ehInfra("Analista de Service Desk Jr")).isFalse();
    }

    @Test
    void aVagaUsaOTituloEAChaveEEEmMinusculas() {
        Vaga v = Vaga.nova("gupy", "DevOps Júnior", "ACME", "", "", "remoto", "https://x/1", "", null);
        assertThat(Trilha.de(v)).isEqualTo(Trilha.DEVOPS);
        assertThat(Trilha.DEVOPS.chave()).isEqualTo("devops");
        assertThat(Trilha.DEV.chave()).isEqualTo("dev");
    }
}
