# GapRadar Collector

Serviço que coleta vagas de TI (estágio, júnior e pleno; remoto ou Grande Florianópolis) de várias fontes e grava no schema `coleta` do Postgres. É uma das três partes do GapRadar: este collector, a API e o front.

## O que ele faz
- A cada 8 horas (`0 0 0/8 * * *`, fuso America/Sao_Paulo) roda um ciclo: primeiro a limpeza (vagas que saíram do ar ficam com `aberta=false` e `encerrada_em`; nada é apagado, e os requisitos delas são arquivados em `coleta.requisito`) e depois a coleta.
- Cada vaga recebe um segmento (tabela abaixo) e as listas de requisitos obrigatórios e desejáveis.
- Vaga repetida faz upsert pela chave; a mesma vaga em outro site só acrescenta o link em `tambem_em`.
- Cada ciclo é registrado em `coleta.execucao`.

## Fontes
Só APIs e páginas públicas, sem login, sem contornar bloqueio. Uma fonte com erro não para as outras.

| Fonte | Como lê |
| --- | --- |
| Gupy, InHire, Greenhouse, Lever, Trampos, Remotar, Enlizt, GitHub | APIs públicas de cada site. Greenhouse e Lever leem uma lista de empresas (padrão no código ou `empresas-*.txt` em `RADAR_HOME`); o iFood entra pelo Greenhouse (`ifoodcarreiras`) |
| Programathor | HTML da lista e da página de cada vaga nova, devagar (o site responde 429) |
| Mercado Livre | API pública do site de vagas (Eightfold): alguns termos de tecnologia no Brasil e o detalhe só da vaga nova. É empresa-alvo: entra vaga de qualquer cidade do Brasil, com o filtro de nível, área e idade valendo |
| Portal de Talentos da Senior | API pública do portal (rota anônima, POST): todas as vagas da Intelbras e alguns termos de tecnologia no portal inteiro |
| Google Vagas (JSearch) | Traz LinkedIn, Indeed e Glassdoor; só com `JSEARCH_API_KEY` |

Nas fontes que abrem a página de cada vaga (Programathor, Mercado Livre e Senior), o anúncio passa antes pelo filtro (nível, área e local no título), o detalhe é aberto no máximo 15 vezes por coleta, com pausa entre pedidos, e a vaga já aberta não é pedida de novo enquanto o collector estiver no ar.

## Segmentos
Precedência: DEVOPS > DADOS > QA > INFRA > PROGRAMACAO > OUTRO. O título decide; se não decidir, a descrição desempata (só com termos específicos: "dados" solto não puxa vaga de dev).

| Código | O que entra |
| --- | --- |
| PROGRAMACAO | Desenvolvedor/programador, engenheiro de software, analista de sistemas, arquiteto de software ou de soluções, tech lead |
| DADOS | Analista, engenheiro, cientista e arquiteto de dados, BI, analytics, ETL, ML engineer |
| QA | QA, analista e engenheiro de testes, automação de testes, SDET |
| DEVOPS | DevOps, SRE, platform engineering, CI/CD, observabilidade, DevSecOps |
| INFRA | Infraestrutura, arquiteto de integrações, NOC, redes, sysadmin, cloud/infra, suporte técnico N1/N2/N3, DBA |
| OUTRO | O que não se encaixa acima |

A migration `V2` reclassifica as vagas já gravadas com essas regras.

## Contrato
Tabelas `coleta.vaga` e `coleta.execucao` criadas pelo Flyway (`V1`), e `coleta.requisito` (`V3`): o arquivo de requisitos, uma linha por vaga, skill e tipo (`OBRIGATORIA` ou `DESEJAVEL`), com o segmento, quando apareceu (`visto_em`) e quando a vaga encerrou (`encerrada_em`). Sem chave estrangeira para `coleta.vaga`, para o histórico do mercado sobreviver à vaga. A API só lê.

HTTP interno na porta 8080, sem Ingress. O header `X-Collector-Token` precisa ser igual a `COLLECTOR_TOKEN`; sem ele, 401. O `/actuator/health` é livre.

| Rota | Resposta |
| --- | --- |
| `POST /internal/coletar` | 202 `{execucaoId}`; 409 se já houver ciclo rodando |
| `GET /internal/execucoes/ultima` | `{id, inicio, fim, origem, novas, verificadas, encerradas, erros, rodando}` |
| `POST /internal/importar` `{texto?, url?}` | 201 `{id}` ("Colar vaga") |

## Como rodar
Variáveis de ambiente: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `COLLECTOR_TOKEN` e `TZ`. Opcionais: `RADAR_HOME` (pasta dos `empresas-*.txt`) e `JSEARCH_API_KEY`. Sem `JSEARCH_API_KEY` a fonte do Google Vagas (que traz LinkedIn, Indeed e Glassdoor) fica desligada; com ela, o uso da cota grátis (200 pedidos por mês) fica na tabela `coleta.jsearch_uso`, então deploy e reinício não zeram a conta.

```bash
./mvnw test          # testes (H2 em modo PostgreSQL)
./mvnw spring-boot:run
docker build -t gap-radar-collector .
```

## Autores

Projeto desenvolvido em conjunto por **[Diego Fabro](https://github.com/fabrodiego)** e **[Rafael Gutubir](https://github.com/gutubir)**.

A base original — a coleta de vagas, a classificação por perfil e a própria ideia do radar — foi criada pelo **[Rafael Gutubir](https://github.com/gutubir)**. A partir dela, evoluímos juntos o projeto para o GapRadar. Este serviço concentra a coleta, a classificação por segmento e a atualização do status das vagas.
