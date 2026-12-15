package dev.fabrodiego.gapradar.collector.coleta;

import static org.assertj.core.api.Assertions.assertThat;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import org.junit.jupiter.api.Test;

class FiltroVagasTest {

    FiltroVagas filtro = new FiltroVagas();

    static Vaga v(String titulo, String cidade, String modelo, String descricao) {
        return Vaga.nova("gupy", titulo, "Empresa", cidade, "", modelo, "https://x/" + titulo.hashCode(), descricao, null);
    }

    @Test
    void juniorRemotoPassa() {
        assertThat(filtro.aceita(v("Desenvolvedor Java Júnior", "", "remoto", "Venha trabalhar com a gente."))).isTrue();
    }

    @Test
    void hibridoEmPalhocaPassa() {
        assertThat(filtro.aceita(v("Dev Jr Front-end", "Palhoça", "hibrido", "Vaga híbrida."))).isTrue();
        assertThat(filtro.aceita(v("Estágio em Desenvolvimento", "São José", "presencial", "Estágio."))).isTrue();
    }

    @Test
    void devopsEInfraJuniorPassamMasSuporteNao() {
        assertThat(filtro.aceita(v("DevOps Júnior", "", "remoto", "Pipelines e Docker."))).isTrue();
        assertThat(filtro.aceita(v("Estágio em Infraestrutura de TI", "Florianópolis", "presencial", "Servidores."))).isTrue();
        assertThat(filtro.aceita(v("Analista Cloud Jr", "", "remoto", "AWS."))).isTrue();
        // ele quer sair do suporte: helpdesk e atendimento técnico continuam de fora
        assertThat(filtro.aceita(v("Analista de Suporte Técnico N1", "", "remoto", "Atendimento a usuários."))).isFalse();
        assertThat(filtro.aceita(v("Técnico de Help Desk", "Florianópolis", "presencial", "Chamados."))).isFalse();
        // o nível e o local valem para a trilha nova também
        assertThat(filtro.aceita(v("DevOps Sênior", "", "remoto", "Kubernetes."))).isFalse();
        assertThat(filtro.aceita(v("DevOps Júnior", "São Paulo", "presencial", "Docker."))).isFalse();
    }

    @Test
    void vagaPublicadaHaMaisDe60DiasFora() {
        Vaga velha = Vaga.nova("gupy", "Desenvolvedor Júnior", "E", "", "", "remoto", "https://x/velha", "x",
                java.time.Instant.now().minus(java.time.Duration.ofDays(90)));
        Vaga nova = Vaga.nova("gupy", "Desenvolvedor Júnior", "E", "", "", "remoto", "https://x/nova", "x",
                java.time.Instant.now().minus(java.time.Duration.ofDays(10)));
        assertThat(filtro.aceita(velha)).isFalse();
        assertThat(filtro.aceita(nova)).isTrue();
    }

    @Test
    void anoPassadoNoTituloEhProcessoVelho() {
        int ano = java.time.Year.now().getValue();
        assertThat(filtro.aceita(v("025/" + (ano - 1) + " (LAB)- Estágio em Desenvolvimento Full Stack", "", "remoto",
                "Estágio."))).isFalse();
        assertThat(filtro.aceita(v("Programa de Estágio em Desenvolvimento " + (ano + 1), "", "remoto", "Estágio.")))
                .isTrue();
        assertThat(filtro.aceita(v("Estágio em Desenvolvimento " + ano, "", "remoto", "Estágio."))).isTrue();
    }

    @Test
    void soVagaDeDesenvolvimento() {
        // o Remotar devolve vagas de outras áreas para a busca "estágio"
        assertThat(filtro.aceita(v("Estágio em Recursos Humanos", "", "remoto", "Estágio em RH."))).isFalse();
        assertThat(filtro.aceita(v("Estagiário Designer Gráfico Digital", "", "remoto", "Estágio."))).isFalse();
        assertThat(filtro.aceita(v("Analista de Inbound Marketing Júnior", "", "remoto", "Vaga júnior."))).isFalse();
        assertThat(filtro.aceita(v("Enterprise Architect", "", "remoto", "Vaga júnior."))).isFalse();

        assertThat(filtro.aceita(v("Desenvolvedor(a) Fullstack Júnior", "", "remoto", "Vaga."))).isTrue();
        assertThat(filtro.aceita(v("Estágio — Inteligência Artificial e Desenvolvimento Full Stack", "", "remoto",
                "Estágio."))).isTrue();
        assertThat(filtro.aceita(v("Software Engineer Jr", "", "remoto", "Vaga."))).isTrue();
        assertThat(filtro.aceita(v("Trainee de Qualidade (QA / Testes)", "", "remoto", "Trainee."))).isTrue();
        assertThat(filtro.aceita(v("Programador Júnior", "", "remoto", "Vaga."))).isTrue();
        assertThat(filtro.aceita(v("Engenheiro de Dados Azure Júnior", "", "remoto", "Vaga."))).isTrue();
        // título sem área, mas a descrição deixa claro que é desenvolvimento
        assertThat(filtro.aceita(v("Acelera ZG - Estágio", "", "remoto",
                "Programa para pessoas desenvolvedoras iniciantes."))).isTrue();
    }

    @Test
    void juniorOuPlenoNoTituloPassa() {
        assertThat(filtro.aceita(v("Desenvolvedor Java Júnior/Pleno", "", "remoto", "Vaga."))).isTrue();
        assertThat(filtro.aceita(v("Dev Backend Jr/Pleno", "", "remoto", "Vaga."))).isTrue();
        assertThat(filtro.aceita(v("Desenvolvedor Júnior ou Pleno", "", "remoto", "Vaga."))).isTrue();
        assertThat(filtro.aceita(v("Desenvolvedor Pleno/Júnior", "", "remoto", "Vaga."))).isTrue();
        // sênior junto continua fora
        assertThat(filtro.aceita(v("Desenvolvedor Júnior/Pleno/Sênior", "", "remoto", "Vaga."))).isFalse();
        assertThat(filtro.aceita(v("Desenvolvedor Pleno/Sênior", "", "remoto", "Vaga júnior."))).isFalse();
    }

    @Test
    void plSqlNoTituloNaoEhPleno() {
        assertThat(filtro.aceita(v("Desenvolvedor PL/SQL Júnior", "", "remoto", "Vaga."))).isTrue();
    }

    @Test
    void presencialEmSaoPauloFora() {
        assertThat(filtro.aceita(v("Desenvolvedor Júnior", "São Paulo", "presencial", "Presencial."))).isFalse();
    }

    @Test
    void plenoEEstagioPassam() {
        assertThat(filtro.aceita(v("Desenvolvedor Pleno", "", "remoto", "Buscamos alguém júnior ou pleno."))).isTrue();
        assertThat(filtro.aceita(v("Estagiário em Desenvolvimento", "Florianópolis", "hibrido", "Estágio."))).isTrue();
    }

    @Test
    void seniorELiderancaFora() {
        assertThat(filtro.aceita(v("Desenvolvedor Java Sr", "", "remoto", "x"))).isFalse();
        assertThat(filtro.aceita(v("Desenvolvedor Backend III", "", "remoto", "x"))).isFalse();
        assertThat(filtro.aceita(v("Tech Lead Java", "", "remoto", "Vaga pleno."))).isFalse();
    }

    @Test
    void remotoQueExigeMorarEmOutroEstadoFora() {
        assertThat(filtro.aceita(v("Desenvolvedor Júnior", "", "remoto",
                "Vaga remota, porém é necessário residir em São Paulo para encontros mensais."))).isFalse();
        assertThat(filtro.aceita(v("Desenvolvedor Júnior", "", "remoto",
                "Vaga remota, necessário residir no Brasil."))).isTrue();
    }

    @Test
    void semNivelNoTituloDependeDaDescricao() {
        assertThat(filtro.aceita(v("Desenvolvedor de Sistemas", "", "remoto", "Nível: Júnior. Requisitos: Java"))).isTrue();
        assertThat(filtro.aceita(v("Desenvolvedor de Sistemas", "", "remoto", "Experiência de 5 anos com Java"))).isFalse();
    }

    @Test
    void vagaEmInglesFora() {
        assertThat(filtro.aceita(v("Junior Software Developer", "", "remoto",
                "We are looking for a junior developer to join our team. You will work with the product team and"
                        + " you should have experience with Java and the cloud."))).isFalse();
    }

    @Test
    void moradiaOlhaSoOLugarLogoDepois() {
        assertThat(filtro.aceita(v("Desenvolvedor Júnior", "", "remoto",
                "Necessário residir em São Paulo. Trabalhamos com scrum."))).isFalse();
        assertThat(filtro.aceita(v("Desenvolvedor Júnior", "", "remoto",
                "Necessário residir em SP; empresa com atuação em todo o Brasil."))).isFalse();
        assertThat(filtro.aceita(v("Desenvolvedor Júnior", "", "remoto",
                "Necessário residir em Santa Catarina."))).isTrue();
    }
}
