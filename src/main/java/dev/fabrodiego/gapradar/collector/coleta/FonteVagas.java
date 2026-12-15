package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.util.List;

/** Um site de onde a coleta automática busca vagas, sem login. */
public interface FonteVagas {

    String nome();

    /** false = pular nesta coleta (ex.: falta a chave da API, ou a cota do dia já foi usada). */
    default boolean ativa() {
        return true;
    }

    List<Vaga> buscar() throws IOException, InterruptedException;
}
