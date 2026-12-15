package dev.fabrodiego.gapradar.collector.vaga;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SegmentoClassifierTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        // um caso por segmento
        "Desenvolvedor Java Júnior|PROGRAMACAO",
        "Analista de Dados Jr|DADOS",
        "Analista de QA Pleno|QA",
        "DevOps Engineer|DEVOPS",
        "Analista de Infraestrutura|INFRA",
        "Assistente Administrativo|OUTRO",
        // regras especiais
        "Engenheiro de Dados|DADOS",
        "Arquiteto de Dados|DADOS",
        "Arquiteto de Integrações|INFRA",
        "Arquiteto de Software|PROGRAMACAO",
        "Arquiteto de Soluções|PROGRAMACAO",
        "Analista de Sistemas|PROGRAMACAO",
        "Analista de Suporte|INFRA",
        "Analista de BI|DADOS",
        "DBA Oracle|INFRA",
        "Analista de Banco de Dados|INFRA",
        "Cloud Engineer AWS|INFRA",
        "Cloud Engineer SRE|DEVOPS",
        "Cloud Platform Engineer|DEVOPS",
        "Cloud Engineer CI/CD|DEVOPS",
        "Dev QA|QA",
        // títulos reais variados (pt e en)
        "Software Engineer (Backend)|PROGRAMACAO",
        "Desenvolvedora Front-end React Pleno|PROGRAMACAO",
        "Programador PHP|PROGRAMACAO",
        "Engenheiro de Software Sênior|PROGRAMACAO",
        "Tech Lead Java|PROGRAMACAO",
        "Desenvolvedor Mobile Flutter|PROGRAMACAO",
        "Data Engineer|DADOS",
        "Machine Learning Engineer|DADOS",
        "Cientista de Dados|DADOS",
        "SDET|QA",
        "Software Engineer in Test|QA",
        "Site Reliability Engineer|DEVOPS",
        "Engenheiro de Plataforma|DEVOPS",
        "Analista de Suporte Técnico N2|INFRA",
        "Analista de NOC|INFRA",
        "Administrador de Redes|INFRA",
        "SysAdmin Linux|INFRA",
        "Estágio em Tecnologia da Informação|OUTRO",
        "Data Center Technician|INFRA",
        "Desenvolvedor Cloud|PROGRAMACAO",
    })
    void classificaPeloTitulo(String titulo, Segmento esperado) {
        assertThat(SegmentoClassifier.classificar(titulo, "")).isEqualTo(esperado);
    }

    @Test
    void ignoraAcentoEMaiuscula() {
        assertThat(SegmentoClassifier.classificar("ANALISTA DE INFRAESTRUTURA", null)).isEqualTo(Segmento.INFRA);
        assertThat(SegmentoClassifier.classificar("engenheiro de software", null)).isEqualTo(Segmento.PROGRAMACAO);
        assertThat(SegmentoClassifier.classificar("Análise de Teştes".replace("ş", "s"), null)).isEqualTo(Segmento.QA);
    }

    @Test
    void semPistaNoTituloUsaADescricao() {
        assertThat(SegmentoClassifier.classificar("Especialista Jr", "Vai desenvolver APIs com Java e Spring"))
                .isEqualTo(Segmento.PROGRAMACAO);
        assertThat(SegmentoClassifier.classificar("Especialista", "Pipelines de dados, ETL e Power BI"))
                .isEqualTo(Segmento.DADOS);
        assertThat(SegmentoClassifier.classificar("Especialista", "Testes automatizados com Selenium e Cypress"))
                .isEqualTo(Segmento.QA);
        assertThat(SegmentoClassifier.classificar("Especialista", "Pipelines CI/CD, Terraform e observabilidade"))
                .isEqualTo(Segmento.DEVOPS);
        assertThat(SegmentoClassifier.classificar("Especialista", "Suporte técnico, redes e Active Directory"))
                .isEqualTo(Segmento.INFRA);
    }

    @Test
    void dadosSozinhoNaDescricaoNaoPuxaVagaDeDev() {
        String desc = "Vamos desenvolver APIs em Java com Spring, gravando dados no banco. Os dados dos clientes "
                + "passam por validação de dados.";
        assertThat(SegmentoClassifier.classificar("Especialista Jr", desc)).isEqualTo(Segmento.PROGRAMACAO);
        assertThat(SegmentoClassifier.classificar("Especialista", "Trabalhar com dados e dados e dados"))
                .isEqualTo(Segmento.OUTRO);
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
        assertThat(repo.segmento(dev.id())).isEqualTo("PROGRAMACAO");
        assertThat(repo.segmento(qa.id())).isEqualTo("QA");
    }
}
