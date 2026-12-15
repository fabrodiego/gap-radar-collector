package dev.fabrodiego.gapradar.collector;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Chaves de API: da variável de ambiente ou do arquivo .env na pasta do projeto (que está no .gitignore). */
public final class Segredos {

    private Segredos() {}

    /** O valor de {@code nome}, ou null se não estiver configurado. */
    public static String ler(Path env, String nome) {
        String daVariavel = System.getenv(nome);
        if (daVariavel != null && !daVariavel.isBlank()) {
            return daVariavel.strip();
        }
        try {
            if (Files.exists(env)) {
                for (String linha : Files.readAllLines(env)) {
                    if (linha.strip().startsWith(nome + "=")) {
                        String v = linha.substring(linha.indexOf('=') + 1).strip().replace("\"", "");
                        return v.isEmpty() ? null : v;
                    }
                }
            }
        } catch (IOException ignorada) {
            // .env ilegível: segue como se não tivesse a chave
        }
        return null;
    }
}
