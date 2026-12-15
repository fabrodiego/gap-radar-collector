package dev.fabrodiego.gapradar.collector.vaga;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SegmentoClassifierTest {

    @ParameterizedTest
    @CsvSource({
        "Analista de QA Pleno, QA",
        "Analista de Testes, QA",
        "Quality Assurance Engineer, QA",
        "Tester Jr, QA",
        "DevOps Engineer, DEVOPS",
        "SRE Sênior, DEVOPS",
        "Platform Engineer, DEVOPS",
        "Cloud Engineer, DEVOPS",
        "Analista de Dados Jr, DADOS",
        "Data Engineer, DADOS",
        "Analista de BI, DADOS",
        "Cientista de Dados, DADOS",
        "Analytics Engineer, DADOS",
        "Analista de Infraestrutura, INFRA",
        "Analista de Suporte N1, INFRA",
        "Técnico de Redes, INFRA",
        "SysAdmin Linux, INFRA",
        "Analista de Sistemas Jr, ANALISTA_SISTEMAS",
        "Analista de Requisitos, ANALISTA_SISTEMAS",
        "Analista Funcional, ANALISTA_SISTEMAS",
        "Desenvolvedor Java Jr, DEV",
        "Engenheiro de Software, DEV",
        "Programador PHP, DEV",
        "Backend Developer, DEV",
        "Dev Frontend React, DEV",
        "Fullstack Engineer, DEV",
        "Desenvolvedor Mobile, DEV",
        "Gerente Comercial, OUTRO",
    })
    void classificaPeloTitulo(String titulo, Segmento esperado) {
        assertThat(SegmentoClassifier.classificar(titulo, null)).isEqualTo(esperado);
    }

    @ParameterizedTest
    @CsvSource({
        "Engenheiro de Dados, DADOS",
        "Desenvolvedor de Testes Automatizados, QA",
        "Dev QA, QA",
        "Analista de Dados e Desenvolvedor, DADOS",
        "Desenvolvedor DevOps, DEVOPS",
        "Analista de Sistemas e Suporte, INFRA",
        "Analista de Sistemas Desenvolvedor, ANALISTA_SISTEMAS",
        "Database Developer, DEV",
        "Cloud Engineer Backend, DEVOPS",
    })
    void ambiguosSeguemAPrecedencia(String titulo, Segmento esperado) {
        assertThat(SegmentoClassifier.classificar(titulo, null)).isEqualTo(esperado);
    }

    @Test
    void tituloDecideMesmoComDescricaoDeOutraArea() {
        assertThat(SegmentoClassifier.classificar("Desenvolvedor Java", "Trabalhamos com data lake, dados, BI e QA"))
                .isEqualTo(Segmento.DEV);
    }

    @Test
    void semPistaNoTituloUsaDescricao() {
        assertThat(SegmentoClassifier.classificar("Especialista Jr", "Vai desenvolver APIs e fazer backend"))
                .isEqualTo(Segmento.DEV);
        assertThat(SegmentoClassifier.classificar("Especialista", "Análise de dados, dashboards de BI e analytics"))
                .isEqualTo(Segmento.DADOS);
    }

    @Test
    void semPistaEmLugarNenhumEOutro() {
        assertThat(SegmentoClassifier.classificar("Especialista", "Atendimento ao cliente")).isEqualTo(Segmento.OUTRO);
        assertThat(SegmentoClassifier.classificar(null, null)).isEqualTo(Segmento.OUTRO);
    }

    @Test
    void repositorioGravaOSegmentoNaColeta() {
        var repo = new VagaRepository(dev.fabrodiego.gapradar.collector.BancoDeTeste.novo());
        var dev = Vaga.nova("gupy", "Dev Java", "A", "X", "SC", "remoto", "https://a.com/1", "", Instant.now());
        var qa = Vaga.nova("gupy", "Analista de QA", "B", "X", "SC", "remoto", "https://b.com/2", "", Instant.now());
        repo.salvar(dev);
        repo.salvar(qa);
        assertThat(repo.segmento(dev.id())).isEqualTo("DEV");
        assertThat(repo.segmento(qa.id())).isEqualTo("QA");
    }
}
