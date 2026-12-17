package dev.fabrodiego.gapradar.collector.web;

import dev.fabrodiego.gapradar.collector.coleta.BloqueadoException;
import dev.fabrodiego.gapradar.collector.coleta.ColetaAgendada;
import dev.fabrodiego.gapradar.collector.coleta.ColetaService;
import dev.fabrodiego.gapradar.collector.coleta.Execucao;
import dev.fabrodiego.gapradar.collector.coleta.ExecucaoRepository;
import dev.fabrodiego.gapradar.collector.coleta.ImportadorManual;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal")
public class InternoController {

    public record Importar(String texto, String url) {}

    private final ColetaService coleta;
    private final ExecucaoRepository execucoes;
    private final ImportadorManual importador;
    private final ColetaAgendada agenda;

    public InternoController(ColetaService coleta, ExecucaoRepository execucoes, ImportadorManual importador,
            ColetaAgendada agenda) {
        this.coleta = coleta;
        this.execucoes = execucoes;
        this.importador = importador;
        this.agenda = agenda;
    }

    @PostMapping("/coletar")
    public ResponseEntity<Map<String, Object>> coletar() {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("execucaoId", coleta.iniciar("MANUAL")));
    }

    @GetMapping("/execucoes/ultima")
    public ResponseEntity<Map<String, Object>> ultima() {
        var ultima = execucoes.ultima();
        if (ultima.isEmpty()) {
            return ResponseEntity.ok(Map.of("rodando", coleta.rodando(), "proximaEm", agenda.proximaEm()));
        }
        Execucao e = ultima.get();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id());
        m.put("inicio", e.inicio());
        m.put("fim", e.fim());
        m.put("origem", e.origem());
        m.put("novas", e.novas());
        m.put("verificadas", e.verificadas());
        m.put("encerradas", e.encerradas());
        m.put("erros", e.erros());
        m.put("rodando", coleta.rodando());
        m.put("proximaEm", agenda.proximaEm());
        return ResponseEntity.ok(m);
    }

    @PostMapping("/importar")
    public ResponseEntity<Map<String, Object>> importar(@RequestBody Importar corpo) {
        var vaga = importador.importar(corpo.url(), corpo.texto());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", coleta.importar(vaga)));
    }

    @ExceptionHandler(ColetaService.ColetaEmAndamentoException.class)
    ResponseEntity<Map<String, String>> emAndamento(ColetaService.ColetaEmAndamentoException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler({IllegalArgumentException.class, BloqueadoException.class})
    ResponseEntity<Map<String, String>> invalido(RuntimeException e) {
        return ResponseEntity.badRequest().body(Map.of("erro", String.valueOf(e.getMessage())));
    }
}
