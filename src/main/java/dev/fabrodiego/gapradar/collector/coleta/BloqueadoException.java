package dev.fabrodiego.gapradar.collector.coleta;

/** O site pediu login ou bloqueou a leitura automática. Não tentamos contornar. */
public class BloqueadoException extends RuntimeException {

    public BloqueadoException(String mensagem) {
        super(mensagem);
    }
}
