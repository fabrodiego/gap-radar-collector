package dev.fabrodiego.gapradar.collector.coleta;

import dev.fabrodiego.gapradar.collector.vaga.Vaga;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Trampos.co: vagas de agências e empresas de comunicação e tecnologia, pela API pública que o próprio site usa.
 * A lista tem todas as áreas e não traz a descrição: só busca o detalhe das vagas de TI e dados que o título e o
 * local não descartam.
 */
@Component
public class TramposFonte implements FonteVagas {

    static final String API = "https://trampos.co/api/v2/opportunities";
    static final int MAX_PAGINAS = 20;
    static final Set<String> AREAS = Set.of("ti", "dados");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final FiltroVagas filtro;
    private final GreenhouseFonte.Http http;

    @Autowired
    public TramposFonte(FiltroVagas filtro) {
        this(filtro, comHttpJson());
    }

    TramposFonte(FiltroVagas filtro, GreenhouseFonte.Http http) {
        this.filtro = filtro;
        this.http = http;
    }

    private static GreenhouseFonte.Http comHttpJson() {
        HttpJson json = new HttpJson();
        return (uri, x) -> json.get(uri, "Trampos", Map.of());
    }

    @Override
    public String nome() {
        return "trampos";
    }

    @Override
    public List<Vaga> buscar() throws IOException, InterruptedException {
        List<Vaga> out = new ArrayList<>();
        int paginas = 1;
        for (int p = 1; p <= Math.min(paginas, MAX_PAGINAS); p++) {
            JsonNode raiz = JSON.readTree(http.get(URI.create(API + "?page=" + p), ""));
            paginas = raiz.path("pagination").path("total_pages").asInt(1);
            for (JsonNode o : raiz.path("opportunities")) {
                Vaga anuncio = converter(o);
                if (anuncio == null || !AREAS.contains(GreenhouseFonte.texto(o, "category_slug"))
                        || filtro.descartaPeloAnuncio(anuncio)) {
                    continue;
                }
                Thread.sleep(300);
                Vaga v = converter(JSON.readTree(http.get(URI.create(API + "/" + o.path("id").asLong()), ""))
                        .path("opportunity"));
                if (v != null) {
                    out.add(v);
                }
            }
            Thread.sleep(300);
        }
        return out;
    }

    /** Da lista (sem descrição) ou do detalhe (com descrição, requisitos, regime e salário). */
    static Vaga converter(JsonNode o) {
        long id = o.path("id").asLong(0);
        String titulo = GreenhouseFonte.texto(o, "name");
        if (id == 0 || titulo.isEmpty()) {
            return null;
        }
        String modelo = o.path("home_office").asBoolean(false) ? "remoto"
                : o.path("hybrid").asBoolean(false) ? "hibrido" : "presencial";
        String empresa = GreenhouseFonte.texto(o, "custom_company_name");
        if (empresa.isEmpty()) {
            empresa = GreenhouseFonte.texto(o.path("company"), "name");
        }
        StringBuilder desc = new StringBuilder(GreenhouseFonte.texto(o, "description"));
        String requisitos = GreenhouseFonte.texto(o, "prerequisite");
        if (!requisitos.isEmpty()) {
            desc.append("\n\nRequisitos:\n").append(requisitos);
        }
        String extra = GreenhouseFonte.texto(o, "desirable");
        if (!extra.isEmpty()) {
            desc.append("\n\nDiferenciais:\n").append(extra);
        }
        String outras = GreenhouseFonte.texto(o, "other_info");
        if (!outras.isEmpty()) {
            desc.append("\n\n").append(outras);
        }
        String regime = GreenhouseFonte.texto(o, "regime");
        if (!regime.isEmpty() && !regime.equalsIgnoreCase("INDIFERENTE")) {
            desc.append("\n\nRegime: ").append(regime);
        }
        String salario = GreenhouseFonte.texto(o, "salary");
        if (!salario.isEmpty() && !salario.toUpperCase().contains("DIVULGAD")) {
            desc.append("\nSalário: ").append(salario);
        }
        String cidade = modelo.equals("remoto") ? "" : GreenhouseFonte.texto(o, "city");
        Instant publicada = GreenhouseFonte.data(GreenhouseFonte.texto(o, "published_at"));
        return Vaga.nova("trampos", titulo, empresa, cidade, GreenhouseFonte.texto(o, "state"), modelo,
                "https://trampos.co/oportunidades/" + id, desc.toString().replace("\r", "").strip(), publicada);
    }
}
