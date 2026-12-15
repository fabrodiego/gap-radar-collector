# GapRadar Collector

Serviço que coleta vagas de TI (estágio, júnior e pleno; remoto ou Grande Florianópolis) de várias fontes e grava no schema `coleta` do Postgres. É uma das três partes do GapRadar: este collector, a API e o front. Eu separei o serviço a partir do Radar de Vagas original, e o crédito da base de código é do Rafael (autor do projeto original).

## O que ele faz
- A cada 8 horas (`0 0 0/8 * * *`, fuso America/Sao_Paulo) roda um ciclo: primeiro a limpeza (vagas que saíram do ar ficam com `aberta=false` e `encerrada_em`; nada é apagado) e depois a coleta.
- Cada vaga recebe o segmento (DEV, DADOS, QA, ANALISTA_SISTEMAS, DEVOPS, INFRA, OUTRO) e as listas de requisitos obrigatórios e desejáveis.
- Vaga repetida faz upsert pela chave; a mesma vaga em outro site só acrescenta o link em `tambem_em`.
- Cada ciclo é registrado em `coleta.execucao`.

## Contrato
Tabelas `coleta.vaga` e `coleta.execucao` criadas pelo Flyway (`V1`). A API só lê.

HTTP interno na porta 8080, sem Ingress. O header `X-Collector-Token` precisa ser igual a `COLLECTOR_TOKEN`; sem ele, 401. O `/actuator/health` é livre.

| Rota | Resposta |
| --- | --- |
| `POST /internal/coletar` | 202 `{execucaoId}`; 409 se já houver ciclo rodando |
| `GET /internal/execucoes/ultima` | `{id, inicio, fim, origem, novas, verificadas, encerradas, erros, rodando}` |
| `POST /internal/importar` `{texto?, url?}` | 201 `{id}` ("Colar vaga") |

## Como rodar
Variáveis de ambiente: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `COLLECTOR_TOKEN` e `TZ`. Opcionais: `RADAR_HOME` (pasta dos `empresas-*.txt`) e `JSEARCH_API_KEY`.

```bash
./mvnw test          # testes (H2 em modo PostgreSQL)
./mvnw spring-boot:run
docker build -t gap-radar-collector .
```
