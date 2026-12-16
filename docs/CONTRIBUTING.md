# Como contribuir

Este projeto é feito por duas pessoas. O combinado completo está no `CLAUDE.md` da raiz; aqui fica a rotina do dia a dia.

1. Antes de começar: `git switch main && git pull --rebase`.
2. Crie uma branch curta: `feat/...`, `fix/...`, `docs/...`, `ci/...` ou `test/...`.
3. Faça PRs pequenos. Uma branch fica viva por alguns dias, no máximo.
4. Antes de abrir ou atualizar o PR, traga a `main` para a sua branch: `git pull --rebase origin main`.
5. Título do commit e do PR no padrão `tipo(escopo opcional): descrição`, com tipo `feat`, `fix`, `docs`, `ci`, `chore`, `refactor`, `test` ou `perf` (e `!` depois do escopo para quebra de compatibilidade).
6. Preencha o modelo de PR.
7. A outra pessoa revisa e faz o merge. Quem abriu o PR não faz o merge dele.
8. Merge com merge commit (sem squash) e sem apagar a branch.
9. Nunca dê push direto na `main`.
10. Cada commit aparece só no nome de quem o fez, com o e-mail `noreply` do GitHub. Nunca commite segredo, `.env`, PDF de currículo, dump de banco ou dado pessoal.
