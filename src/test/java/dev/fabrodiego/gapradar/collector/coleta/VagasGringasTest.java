package dev.fabrodiego.gapradar.collector.coleta;

import static dev.fabrodiego.gapradar.collector.coleta.FiltroVagasTest.v;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VagasGringasTest {

    FiltroVagas filtro = new FiltroVagas();

    static final String INGLES_LATAM = "We are looking for a junior developer to join our team. You will work with "
            + "Java and the team. This is a remote role open to candidates in LATAM.";

    @Test
    void localEscritoDeRegiaoAbertaViraExterior() {
        assertThat(LocalEscrito.de("Remote - LATAM").modelo()).isEqualTo("exterior");
        assertThat(LocalEscrito.de("Remote, Americas").modelo()).isEqualTo("exterior");
        assertThat(LocalEscrito.de("Latin America").modelo()).isEqualTo("exterior");
        assertThat(LocalEscrito.de("Anywhere").modelo()).isEqualTo("exterior");
        // remoto em um país só continua fora; remoto no Brasil continua remoto
        assertThat(LocalEscrito.de("Remote - USA").modelo()).isEqualTo("presencial");
        assertThat(LocalEscrito.de("Remoto - Brasil").modelo()).isEqualTo("remoto");
        assertThat(LocalEscrito.de("Orlando, FL").modelo()).isEqualTo("presencial");
    }

    @Test
    void remotoEmInglesAbertoAoBrasilEhGringa() {
        var vaga = v("Junior Software Engineer", "", "remoto", INGLES_LATAM);
        assertThat(filtro.gringa(vaga)).isTrue();
        assertThat(filtro.aceita(vaga)).isTrue();
    }

    @Test
    void exteriorPeloLocalEhGringaMesmoSemDescricao() {
        var vaga = v("Junior Backend Developer", "", "exterior", "");
        assertThat(filtro.gringa(vaga)).isTrue();
        assertThat(filtro.aceita(vaga)).isTrue();
    }

    @Test
    void exigeAutorizacaoNosEuaFica_fora() {
        var vaga = v("Junior Software Engineer", "", "exterior", "Remote role. Candidates must be authorized to work "
                + "in the United States. We will not sponsor visas.");
        assertThat(filtro.gringa(vaga)).isFalse();
        assertThat(filtro.aceita(vaga)).isFalse();
    }

    @Test
    void remotoEmInglesSemFalarDoBrasilContinuaFora() {
        var vaga = v("Junior Software Engineer", "", "remoto", "We are looking for a junior developer to join our "
                + "team. You will work with Java and the team and our product with experience.");
        assertThat(filtro.gringa(vaga)).isFalse();
        assertThat(filtro.aceita(vaga)).isFalse();
    }

    @Test
    void nivelEmInglesTambemConta() {
        assertThat(filtro.aceita(v("Software Engineer - Early Career", "", "exterior", ""))).isTrue();
        assertThat(filtro.aceita(v("Associate Software Engineer", "", "exterior", ""))).isTrue();
        assertThat(filtro.aceita(v("Engineering Manager", "", "exterior", ""))).isFalse();
        assertThat(filtro.aceita(v("Software Engineer", "", "exterior",
                "Remote LATAM. 5+ years of experience required."))).isFalse();
    }

    @Test
    void vagaBrasileiraNaoViraGringa() {
        assertThat(filtro.gringa(v("Desenvolvedor Java Júnior", "", "remoto", "Venha trabalhar com a gente."))).isFalse();
    }
}
