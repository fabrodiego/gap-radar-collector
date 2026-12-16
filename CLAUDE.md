# Gap Radar: guia do projeto (para o Claude de cada pessoa)

> Este arquivo vale como `CLAUDE.md` dos três repos. Se você é um assistente lendo isto, siga as regras abaixo antes de qualquer mudança. Se é uma pessoa, é o combinado entre Rafael Gutubir (`gutubir`) e Diego Fabro (`fabrodiego`).
>
> **Atualizado em 2026-12-15** com o que já foi feito e com as decisões que Rafael e Diego tomaram no mesmo dia (seção 6). Roteiro de quem faz o quê: `ROTEIRO-RAFAEL-E-DIEGO.md`.

## 1. O projeto

O Gap Radar coleta vagas de TI, classifica cada uma por segmento, compara com o perfil de cada pessoa, mostra o que falta aprender (os "gaps") e ajuda a preparar a candidatura. É feito por duas pessoas, em três repositórios **públicos**:

| Repo | Papel | Estado |
|---|---|---|
| `fabrodiego/gap-radar-api` | Backend (Java 17, Spring Boot 4.2, Postgres/Flyway, schema `app`). Perfis, match, candidaturas, PDF ATS, dashboard, relatório, login | No ar. O front e a coleta **já saíram daqui** |
| `fabrodiego/gap-radar-frontend` | Tela (hoje React 19 + Vite + TypeScript, servida por nginx; **vai virar Angular**). App instalável no iPhone (PWA) | No ar (React) |
| `fabrodiego/gap-radar-collector` | Coleta (Gupy, InHire, Greenhouse, Lever, Enlizt, Remotar, Trampos, GitHub etc.), classificação por segmento e limpeza das vagas encerradas (schema `coleta`) | No ar |

**Produção:** cada repo tem um `deploy.yml` que builda a imagem e reinicia o deployment. Merge na `main` = deploy (depois do CI verde, a partir da etapa 1).

| Endereço | O que responde |
|---|---|
| `gap-radar.fabrodiego.com` | Front (`/`) e API (`/api`), no mesmo domínio. O cookie de sessão funciona sem CORS |
| `api-gap-radar.fabrodiego.com` | Só a API: `/api`, `/docs` (Swagger) e `/v3/api-docs` (OpenAPI) |
| collector | **Sem domínio público.** Só a API fala com ele, pela rede interna do cluster, com o header `X-Collector-Token` |

O Rafael tem um projeto anterior (`gutubir/radar-vagas`, app local com SQLite) com funcionalidades que ainda faltam aqui: currículo adaptado por vaga, respostas prontas, rascunho de e-mail, cola de entrevista, 3 habilidades da Gupy, bot do Telegram com lembretes e avisos, e coleta de grupos do Telegram. A migração delas é o trabalho das próximas etapas.

## 2. O que já existe (2026-12-15)

**Coleta (collector)**
- Ciclo automático **3 vezes ao dia, às 00h, 08h e 16h (America/Sao_Paulo)**: primeiro a limpeza (marca `aberta=false` nas vagas encerradas e nunca apaga) e depois a coleta.
- Filtro: vagas remotas ou na Grande Florianópolis; estágio, júnior e pleno.
- Cada ciclo fica registrado em `coleta.execucao` (início, fim, origem AGENDADA ou MANUAL, novas, verificadas, encerradas, erros).
- HTTP interno, protegido por token:
  - `POST /internal/coletar` → 202, ou 409 se já houver uma coleta rodando.
  - `GET /internal/execucoes/ultima`
  - `POST /internal/importar` (a função "Colar vaga")

**Segmentos (v2)**, classificados no collector, com uma vaga em um único segmento:

| Segmento | O que entra |
|---|---|
| Programação | Desenvolvedor, programador, engenheiro de software, analista de sistemas, arquiteto de software, tech lead |
| Dados | Analista, engenheiro, cientista e arquiteto de dados, BI, pipelines e ETL, data lake, dataviz, ML |
| QA e Testes | QA, analista e engenheiro de testes, automação de testes, SDET |
| DevOps | Integração entre desenvolvimento e operação: DevOps, SRE, platform engineering, CI/CD, observabilidade |
| Infraestrutura | Infraestrutura, arquiteto de integrações, NOC, redes, cloud, suporte, DBA |
| Outros | O que não se encaixa |

Precedência: DevOps > Dados > QA > Infra > Programação > Outros. O título decide primeiro; a descrição só desempata.

**API**
- **Perfis DIEGO e RAFAEL:**
  - upload do currículo e do PDF do LinkedIn (PDFBox), mais o GitHub pela API pública;
  - skills extraídas por um dicionário, com a origem de cada uma (**sem IA ainda**).
- **Match:** nota de 0 a 100, mais "atende" e "falta" por pessoa.
- **Candidatura por pessoa** (iniciar e concluir), com **PDF ATS** (OpenHTMLtoPDF) que lista primeiro as skills que a vaga pede.
- **Dashboard:**
  - vagas por segmento;
  - match do Diego, do Rafael e dos dois;
  - top gaps por pessoa;
  - candidaturas;
  - vagas novas por dia.
- **Login:**
  - `POST /api/login` grava o cookie `radar_sessao`, que dura 90 dias (HMAC da `RADAR_SENHA`);
  - 5 erros por IP bloqueiam o login por 10 minutos.
- **Coleta pela API:**
  - "Buscar agora" (`POST /api/coletar`) devolve 202 e repassa para o collector;
  - o status vem de `GET /api/coletar/ultima`.

**Front**
- Feed com abas por segmento e faixas: Match dos dois, Só Diego, Só Rafael e Sem match.
- Detalhe da vaga com o bloco de match e as ações por pessoa.
- Telas de Perfis e Dashboard.
- Layout mobile para iPhone 13 Pro e 16 Pro Max: navegação inferior, safe area, filtros recolhíveis.
- Login próprio, PWA (ícone do GapRadar e modo standalone) e tema escuro preto + ciano.
- A coleta é assíncrona: o botão inicia, e o front consulta o andamento a cada 3 s.

**Banco** (Postgres)
- Schema `coleta`: o dono é o collector, e a API só lê.
- Schema `app`: o dono é a API. Guarda situação, etapas, lembretes, perfis e candidaturas.

## 3. Decisões já tomadas (não reabrir sem conversar)

- **Três repos**, sem monorepo.
- **Frontend em Angular** (decidido por Rafael e Diego em 2026-12-15). Reescrita gradual: o React segue no ar até o Angular ter as mesmas telas, e **nenhuma tela nova nasce em React**. Angular com componentes standalone e signals, PWA (app instalável no iPhone) e cliente gerado do OpenAPI da API.
- **Collector escreve no schema `coleta`, a API só lê** (decidido: fica como está; não haverá `POST /api/vagas/entrada`).
- **Perfil de cada pessoa = GitHub (currículo técnico) + PDF (carreira).** O `perfil.yaml` ainda existe na API só como configuração do filtro de faixa: é dívida técnica a remover. Um leitor de PDF com IA, que transforma o texto em experiências e projetos, ainda vai ser construído.
- **Regra de ouro da IA:** nenhum texto gerado cita tecnologia que não está no perfil da pessoa. Texto que viole a regra é descartado.
- **O Radar nunca envia candidatura nem e-mail.** Ele prepara; a pessoa revisa e envia.
- **Telegram:**
  - um bot, num grupo com os dois;
  - avisa por vaga, no geral (não por perfil);
  - botões: "Candidatei (Rafael)", "Candidatei (Diego)", "Descartar" e "Currículo". Descartar vale para os dois.
- **Sem chave de IA:** entrega só o PDF ATS simples e rascunhos com `[COMPLETAR]`.
- **Descartado do projeto antigo:**
  - notificação do Windows;
  - túnel Cloudflare do app local;
  - abrir pasta;
  - "Salvar PDF em pasta" vira "baixar PDF".
- **Não é objetivo:** contornar bloqueio ou login de sites de vagas; publicar como open source com doações (isso é outro projeto).

## 4. Regras de trabalho

**Git**
1. Nunca dar push na `main`. Todo trabalho vai em branch (`feat/...`, `fix/...`, `docs/...`, `ci/...`, `test/...`) e entra por PR.
2. Antes de criar a branch: `git switch main && git pull --rebase`. Antes de abrir ou atualizar o PR: `git pull --rebase origin main` (ou merge da `main`).
3. Branches e PRs pequenos. Uma branch fica viva por alguns dias, no máximo.
4. Título do commit e do PR no padrão `feat:`, `fix:`, `docs:`, `ci:`, `chore:`, `refactor:`, `test:` ou `perf:`, com escopo opcional e `!` para quebra (`feat(api)!: ...`).
5. Cada PR é revisado e mergeado pela **outra** pessoa. Quem abriu não faz merge do próprio PR.
6. Preencher o modelo de PR: o que mudou, como testar, se o contrato mudou, variável nova, segredo.
7. Merge com **merge commit** (sem squash) e **sem apagar a branch**. As branches ficam no histórico como vitrine.

**Identidade dos commits**
- Cada commit e PR aparece **só no nome de quem o fez**, com o e-mail `noreply` do GitHub (`<id>+<usuario>@users.noreply.github.com`), configurado com `git config` dentro do clone. Os repos são públicos, e e-mail pessoal não pode aparecer.
- Sem `Co-Authored-By`, sem "Generated with ...", sem menção a assistente de IA em commit, título ou descrição de PR. Texto em primeira pessoa.

**Segurança (repos públicos)**
- Nunca commitar segredo, token, chave de API, `.env`, `perfil.yaml` real, PDF de currículo, dump de banco, dado pessoal, IP interno nem detalhe da infra.
- Variáveis novas entram só como nome no `.env.example`.
- Segredos de produção ficam em Secrets do Kubernetes e do GitHub.
- Workflow de PR nunca roda em runner `self-hosted`, e nenhum workflow usa `pull_request_target`.
- Não contornar login, CAPTCHA ou bloqueio de nenhum site.

**Código**
- Seguir o padrão de cada repo: pacotes em português (`dev.fabrodiego.gapradar.api` / `.collector`), `record` para dados, Flyway para o schema.
- Mudança de schema = migração nova. Nunca editar uma migração já aplicada.
  - API: `V<n>__...` no schema `app`.
  - Collector: `V<n>__...` no schema `coleta`.
- O teste vem junto com a mudança (TDD quando houver comportamento):
  - **API e collector:** `./mvnw test` na raiz do repo (H2 em modo PostgreSQL, sem variáveis de ambiente).
  - **Front:** `npm ci && npm run lint && npm run build` (o Angular terá os comandos próprios, definidos na etapa 2).
  - Collector: 4 testes de `InternoControllerTest` falham no Windows do Rafael ("Unable to establish loopback connection"). Não é bug de código; não alterar os testes. O CI em Linux é a referência.
- Mudou endpoint? Atualizar o OpenAPI no mesmo PR. Hoje o springdoc gera o contrato a partir do código.
- Em dúvida entre duas abordagens que mudam o que o outro repo vê (contrato, banco, deploy), parar e perguntar à pessoa.

## 5. Como o assistente deve agir

- Ler este guia, `docs/MAPA.md` e o plano da etapa atual (`docs/plans/`) antes de mexer em qualquer coisa.
- Trabalhar uma tarefa do plano por vez, na ordem, marcando o que ficou pronto.
- Antes de qualquer ação com efeito fora da máquina (push, abrir PR, mexer na configuração do GitHub, deploy), dizer o que vai fazer e esperar o ok da pessoa, a menos que ela já tenha pedido isso explicitamente.
- Nunca mergear PR nem editar branch protection sem a pessoa pedir.
- Conferir o resultado antes de dizer que está pronto: rodar os testes, olhar o CI e, se foi para produção, olhar o deploy.

## 6. Onde a implementação divergiu do combinado (resolvido em 2026-12-15)

**Decisões de Rafael e Diego:** (1) manter o collector escrevendo em `coleta` e a API só lendo; (2) tipos do front gerados do OpenAPI na etapa 2, com o Angular; (3) a regra 5 vale daqui para frente; (4) histórico antigo com o e-mail pessoal do Diego: ficou como está, decisão e e-mail do Diego; (5) **Angular confirmado**. A tarefa da seção 8 fica para depois da etapa 1 e vira a primeira tela do Angular. Nomes dos checks: `testes`, `titulo` e `branch-atualizada` (um job `testes` em cada repo, porque o front e o collector já saíram da API). Branches ficam no histórico; ninguém apaga nada agora.


| # | Combinado | Como está hoje | Por quê / o que decidir |
|---|---|---|---|
| 1 | O collector envia vagas por um endpoint da API e não escreve no banco | O collector **escreve no schema `coleta`**, e a API **só lê** esse schema (usuários de banco separados, com permissão só de leitura para a API) | Ficou mais simples e já está no ar. Decidir: manter, ou trocar por um `POST /api/vagas/entrada` com token de serviço (dá mais isolamento, mas é mais um contrato a manter) |
| 2 | Front e collector geram os tipos a partir do OpenAPI; o CI da API falha se o contrato estiver desatualizado | O OpenAPI existe (`/v3/api-docs`), mas os tipos do front são escritos à mão em `src/api.ts`, e ainda não há CI | Faz parte da etapa 2 |
| 3 | Cada PR é mergeado pela outra pessoa | Até 2026-12-15 o Diego fazia os merges sozinho, de madrugada | Daqui para frente vale a regra 5. Quando a branch protection estiver ativa, ela garante isso |
| 4 | Commits com e-mail `noreply` | Cerca de 29 commits antigos têm o e-mail pessoal do Diego, e os repos já estão públicos | Os clones do Diego já usam o `noreply`. O histórico antigo continua exposto. Reescrever o histórico é destrutivo; decidir junto |
| 5 | Front em React | **Proposta do Diego: migrar para Angular** | Decidir **antes** de começar a UI/UX da coleta, para ninguém refazer trabalho. Ver a seção 8 |

## 7. Etapas e estado

| # | Etapa | Estado |
|---|---|---|
| 1 | Travas e CI nos três repos | Plano pronto (`2026-12-15-etapa-1-travas-e-ci.md`), execução pelo Rafael via PRs |
| 2 | Separar front e collector da API, entrada de vagas, contrato OpenAPI | **Separação feita e no ar.** Faltam os itens 1 e 2 da seção 6 |
| 3 | Migrar os dados do Rafael (SQLite → Postgres) | A planejar. O banco de produção é novo (`gap_radar`) e já tem o schema `coleta` (v2) e o `app` (v1) |
| 4 | Base de IA e de carreira (cliente Claude, checagem de verdade, leitor do PDF) | A planejar |
| 5 | "Preparar" e painel da vaga (currículo adaptado, respostas, e-mail, entrevista, habilidades da Gupy) | A planejar. O PDF ATS simples já existe |
| 6 | Avisos (bot do Telegram, lembretes, Telegram e Discord) | A planejar |
| 7 | Grupos do Telegram no collector | A planejar |

**Etapa 1, o que depende do Diego (admin):**
- revisar e fazer o merge dos PRs do Rafael;
- o PR do `deploy.yml` mexe em produção: acompanhar o primeiro deploy;
- em Settings de cada repo:
  - ligar **Secret scanning** e **Push protection**;
  - em Actions → General, exigir aprovação para workflows de PR de fora;
  - depois que os checks existirem, ativar a branch protection da `main`: exigir PR, 1 aprovação, os checks `testes`, `titulo` e `branch-atualizada`, branch atualizada e sem force push. Sem apagar branches.

## 8. Tarefa adiada: UI/UX da coleta (primeira tela do Angular)

*Fica depois da etapa 1 e de o projeto Angular existir (etapa 2). Já nasce em Angular; o PR pequeno da API com `proximaEm` pode andar antes.*

**Objetivo:** deixar claro, na tela, quando foi a última coleta, quando é a próxima e o que está acontecendo durante uma coleta manual.

1. **Próxima coleta automática:** mostrar "Próxima coleta automática: hoje às 16:00" (ou "amanhã às 00:00"). Os horários são fixos: 00h, 08h e 16h, horário de Brasília.
   - Recomendado: a API expõe `proximaEm` em `GET /api/coletar/ultima`, ou num `GET /api/coletar/agenda`, calculado a partir do mesmo cron do collector. Assim o horário fica num lugar só e o front não fica com uma cópia.
   - Precisa de um PR pequeno na API (e talvez no collector, que é o dono do cron) antes do front.
2. **Última coleta:** "Última coleta: hoje às 08:00 · 12 novas · 3 encerradas", com o tempo relativo ("há 2 h"). Quando a última execução tiver erros, mostrar um aviso discreto com a lista de fontes que falharam.
3. **Coleta manual (botão "Buscar vagas agora"):**
   - ao tocar, o botão vira um **indicador de progresso** (ícone girando ou barra indeterminada) com "Buscando vagas…" e fica desabilitado;
   - o front consulta `GET /api/coletar/ultima` a cada 3 s até `rodando=false`;
   - no fim, mostrar um aviso temporário: "12 novas, 3 encerradas", e recarregar o feed;
   - se já houver uma coleta rodando (409), entrar no mesmo estado de progresso;
   - se o coletor estiver fora (502), mostrar uma mensagem amigável e o botão "Tentar de novo";
   - respeitar `prefers-reduced-motion` (sem animação, só o texto).
4. **Mobile primeiro:** iPhone 13 Pro (390×844) e 16 Pro Max (440×956); tema escuro preto + ciano; áreas de toque com 44 px ou mais.
5. **Pronto quando:** `npm run lint && npm run build` passa, há prints do iPhone nos estados (parado, coletando, concluído e erro) no PR, e o Diego revisou e fez o merge.
