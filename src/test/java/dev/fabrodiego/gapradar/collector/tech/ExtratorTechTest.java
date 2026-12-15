package dev.fabrodiego.gapradar.collector.tech;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ExtratorTechTest {

    DicionarioTech dic = new DicionarioTech();
    ExtratorTech extrator = new ExtratorTech(dic);

    @Test
    void reconheceAliasesPeloNomeCanonico() {
        assertThat(dic.canonicas("Experiência com SpringBoot, JS, NodeJS, Postgres e CSharp/dotnet"))
                .contains("Spring Boot", "JavaScript", "Node.js", "PostgreSQL", "C#", ".NET");
        assertThat(dic.canonicas("Golang e Go são legais; vamos go!")).contains("Go");
        assertThat(dic.canonicas("JavaScript")).doesNotContain("Java");
        assertThat(dic.canonicas("React Native")).contains("React Native").doesNotContain("React");
        assertThat(dic.canonicas("C# e .NET Core")).contains("C#", ".NET");
    }

    @Test
    void separaDiferenciais() {
        Requisitos r = extrator.extrair("""
                Requisitos:
                - Java e Spring Boot
                - SQL
                Diferenciais:
                - Docker
                - AWS
                Benefícios:
                - Vale refeição na AWS Store
                """);
        assertThat(r.obrigatorias()).containsExactlyInAnyOrder("Java", "Spring Boot", "SQL");
        assertThat(r.desejaveis()).containsExactlyInAnyOrder("Docker", "AWS");
    }

    @Test
    void diferencialNaMesmaLinha() {
        Requisitos r = extrator.extrair("Requisitos: Python e Django\nSerá um diferencial: Docker, Kubernetes");
        assertThat(r.obrigatorias()).containsExactlyInAnyOrder("Python", "Django");
        assertThat(r.desejaveis()).containsExactlyInAnyOrder("Docker", "Kubernetes");
    }

    @Test
    void techQueApareceNasDuasSecoesFicaObrigatoria() {
        Requisitos r = extrator.extrair("Requisitos: Java\nDesejável: Java avançado, Kafka");
        assertThat(r.obrigatorias()).containsExactly("Java");
        assertThat(r.desejaveis()).containsExactly("Kafka");
    }

    @Test
    void bulletComPalavraChaveNaoViraCabecalho() {
        Requisitos r = extrator.extrair("""
                Requisitos:
                - Conhecimentos em Java e Spring Boot
                - Experiência com Docker será um diferencial
                - Python e AWS
                - Kotlin""");
        assertThat(r.obrigatorias()).containsExactlyInAnyOrder("Java", "Spring Boot", "Python", "AWS", "Kotlin");
        assertThat(r.desejaveis()).containsExactly("Docker");
    }

    @Test
    void fraseCurtaComSeraUmNaoMudaSecao() {
        Requisitos r = extrator.extrair("""
                Sobre a vaga
                Você será um dev Java no time
                Ambiente diferenciado com React""");
        assertThat(r.obrigatorias()).containsExactlyInAnyOrder("Java", "React");
    }

    @Test
    void marcaSeAVagaTemSecoes() {
        assertThat(extrator.extrair("Usamos Java e Go").temSecoes()).isFalse();
        assertThat(extrator.extrair("""
                Requisitos:
                - Java""").temSecoes()).isTrue();
    }

    @Test
    void falsosPositivosEmPortugues() {
        assertThat(dic.canonicas("Entrega Express em 24h")).doesNotContain("Express");
        assertThat(dic.canonicas("API em Node.js com Express")).contains("Express", "Node.js");
        assertThat(dic.canonicas("Programa Spring de inovação")).doesNotContain("Spring Boot");
        assertThat(dic.canonicas("Java com Spring")).contains("Spring Boot");
        assertThat(dic.canonicas("Base REST e sólida")).doesNotContain("REST");
        assertThat(dic.canonicas("Consumo de APIs REST")).contains("REST");
        assertThat(dic.canonicas("Acompanhar o Go-Live do cliente")).doesNotContain("Go");
        assertThat(dic.canonicas("Pagamentos via SWIFT")).doesNotContain("Swift");
        assertThat(dic.canonicas("Apps iOS em Swift")).contains("Swift");
        assertThat(dic.canonicas("Cada Node da rede")).doesNotContain("Node.js");
    }
}
