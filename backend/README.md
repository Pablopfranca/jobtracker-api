# JobTracker API

API REST para registrar e acompanhar candidaturas de emprego. Backend em Java 21 + Spring Boot 3.4.5.

## O que está implementado

- Cadastro e login com JWT.
- Perfil `USER` e `SUPER_ADMIN`.
- Empresas colaborativas com moderação (`PENDING`, `APPROVED`, `REJECTED`).
- Catálogo compartilhado de etapas, administrado pelo superadmin.
- CRUD de candidaturas e movimentação de etapa.
- Histórico de movimentações e observações.
- Dashboard com resumo e distribuição por etapa.
- Flyway, H2 para execução rápida e PostgreSQL via Docker.
- Swagger/OpenAPI.

## Requisitos

- JDK 21
- Docker Desktop (opcional, para PostgreSQL)
- Não é preciso instalar Maven: o Maven Wrapper (`mvnw`) baixa a versão fixada (3.9.9).

## Executar rapidamente com H2

```powershell
.\mvnw.cmd spring-boot:run
```

No Linux ou macOS, use `./mvnw spring-boot:run`.

A aplicação inicia em `http://localhost:8080`. A documentação fica em `http://localhost:8080/swagger-ui.html`.

Banco H2 em memória: `jdbc:h2:mem:jobtracker`. Console: `http://localhost:8080/h2-console` (JDBC URL `jdbc:h2:mem:jobtracker`, usuário `sa`, senha vazia).

## Executar backend e PostgreSQL em containers

```powershell
docker compose up -d --build
docker compose ps
docker compose logs -f backend
```

Requer Docker Compose v2. O build usa uma imagem Temurin 21 com o Maven Wrapper e executa os testes H2 (`-DskipITs`), sem precisar de Docker dentro do build. A imagem final contém apenas o JRE e a aplicação, executada sem root. Não é necessário instalar Java ou Maven no host para este fluxo.

A API fica em `http://localhost:8080`, Swagger em `http://localhost:8080/swagger-ui.html` e saúde em `http://localhost:8080/actuator/health`. O backend aguarda o healthcheck do PostgreSQL e conecta em `postgres:5432` pela rede do Compose. Para o DBeaver, use `127.0.0.1:5433`. Pare a API executada pelo Maven antes de subir o container, para liberar a porta 8080.

O Compose também inicia o Mailpit em `http://127.0.0.1:8025`. Ele captura
os e-mails de recuperação e confirmação sem entregá-los a endereços reais.
O SMTP interno usa `mailpit:1025`. Os links desses e-mails abrem o frontend em
`http://localhost:4200`, que deve estar em execução; defina `FRONTEND_URL` se
ele estiver disponível em outro endereço.

As credenciais padrão são para desenvolvimento. Para sobrescrevê-las, configure `DATABASE_PASSWORD`, `JWT_SECRET`, `SUPERADMIN_EMAIL` e `SUPERADMIN_PASSWORD` em um arquivo `.env` local, ignorado pelo Git e pelo build Docker. Em um volume existente, mudar `DATABASE_PASSWORD` não altera a senha do usuário PostgreSQL; ela precisa ser atualizada no banco. O bootstrap também não deve ser usado como mecanismo de troca da senha de um administrador existente.

O volume `jobtracker_data` é reutilizado. `docker compose down` mantém os dados; `docker compose down -v` os apaga. Volume persistente não substitui backup.

Esta composição atende ao desenvolvimento e à execução em um único host. Para produção, use imagens versionadas publicadas por CI, gestão de segredos, backups e monitoramento. Coloque um proxy com HTTPS diante da API; para várias réplicas, substitua a publicação fixa de 8080 por balanceamento no proxy/orquestrador, dimensione o pool de conexões e execute migrações como etapa controlada do deploy. Considere PostgreSQL gerenciado para disponibilidade e recuperação. Um frontend pode ser outro serviço; se for uma SPA estática, também pode ser publicado em CDN. O navegador deve acessar uma URL pública da API ou `/api` pelo proxy, pois o nome `backend` só resolve dentro da rede Docker.

## Executar a API localmente com PostgreSQL no Docker

```powershell
docker compose up -d postgres
$env:SPRING_PROFILES_ACTIVE="postgres"
$env:DATABASE_URL="jdbc:postgresql://127.0.0.1:5433/jobtracker"
.\mvnw.cmd spring-boot:run
```

O PostgreSQL do Docker usa `127.0.0.1:5433` no Windows e a porta `5432` dentro do container, permitindo manter outra instalação local na porta `5432`. No DBeaver, use host `127.0.0.1`, porta `5433` e banco, usuário e senha `jobtracker`. O volume `jobtracker_data` mantém os dados ao recriar o container; não use `docker compose down -v` para preservar os dados.

Credenciais locais do compose: banco `jobtracker`, usuário `jobtracker`, senha `jobtracker`.

## Superadmin inicial

Por padrão, o sistema cria automaticamente:

- E-mail: `admin@jobtracker.local`
- Senha: `Admin123!`

Altere `SUPERADMIN_EMAIL`, `SUPERADMIN_PASSWORD` e `JWT_SECRET` em ambientes reais. Nunca use os valores padrão em produção.

## Etapas compartilhadas

As migrações Flyway mantêm um catálogo único para todos os usuários, independente
do cadastro de contas. As seis etapas são:

1. Candidatura Enviada
2. Entrevista com RH
3. Entrevista Técnica
4. Teste Técnico
5. Envio de documentação para contratação
6. Encerrada (etapa final)

Toda nova candidatura começa em **Candidatura Enviada**, mesmo se `stageId` for
enviado no POST. A etapa pode ser alterada depois da criação. No PUT, omitir
`stageId` preserva a etapa atual.

Somente `SUPER_ADMIN` pode editar, ordenar, desativar ou reativar etapas pelos
endpoints `/api/admin/stages`. A tela administrativa fica em `/admin/etapas`.
Usuários comuns consultam as etapas ativas para editar suas candidaturas e não
podem cadastrar nem administrar etapas. A etapa inicial não pode ser desativada,
movida da primeira posição ou marcada como final. Encerrada permanece final.

Na atualização de bancos existentes, cópias das etapas padrão são consolidadas,
inclusive nos vínculos das candidaturas e do histórico. Etapas personalizadas
antigas ficam inativas e fora do catálogo, mantendo os vínculos históricos.

## Indicadores do dashboard

`GET /api/dashboard/summary` e `GET /api/dashboard/status-distribution` usam as mesmas regras.
Registros excluídos (exclusão lógica) não entram em nenhum indicador.

- `totalApplications`: todas as candidaturas não excluídas, inclusive as que estão em etapas desativadas.
- `activeApplications` (**Em andamento**): candidaturas em etapas que não são finais, inclusive etapas desativadas.
- `finalApplications` (**Finalizadas**): candidaturas em etapas marcadas como finais no catálogo. Etapa final não significa contratação. O superadmin pode marcar outras etapas como finais, então o nome não deve ser lido como contratação.
- A distribuição tem um item por etapa ativa (`stageId`, `stageName`, `color`, `count`, `historical: false`). Candidaturas em etapas desativadas, ou fora do catálogo ativo, entram num único item com `stageName: "Etapa desativada"`, `historical: true` e sem `stageId`. A soma de `count` é igual a `totalApplications`.
- O filtro de situação da lista usa as mesmas regras de Em andamento e Finalizadas.

## Autenticação

1. `POST /api/auth/register`
2. `POST /api/auth/login`
3. Envie o token recebido em `Authorization: Bearer <token>`.

Exemplo de cadastro:

```json
{
  "name": "Maria",
  "email": "maria@example.com",
  "password": "SenhaForte123"
}
```

## Manutenção da conta

As rotas públicas de recuperação não informam se o e-mail existe:

- `POST /api/auth/password-reset/request` com `{"email":"maria@example.com"}`
- `POST /api/auth/password-reset/confirm` com `{"token":"<token>","newPassword":"NovaSenha123!"}`

Os tokens têm validade de 30 minutos, são armazenados apenas como hash, têm uso único e são limitados a cinco solicitações por hora.

Rotas autenticadas para manutenção:

- `PUT /api/auth/me/name` com `{"name":"Maria Silva"}`
- `POST /api/auth/me/email/request` com `{"email":"novo@example.com"}`
- `POST /api/auth/me/email/confirm` com `{"token":"<token>"}` (também pode ser chamado por um link público)

A alteração de e-mail mantém o endereço atual até a confirmação. O provedor padrão desta versão é `TestEmailSender`, que registra as mensagens em memória para testes e pode ser substituído por uma implementação de `EmailSender` para SMTP ou outro provedor.

## Fluxo sugerido para testar

1. Faça login como superadmin e guarde o token.
2. Cadastre um usuário em `/api/auth/register`.
3. Faça login como usuário.
4. Consulte as etapas compartilhadas em `GET /api/stages`; o cadastro de etapas
por usuários não está disponível.
5. Crie uma empresa em `POST /api/companies`:
```json
{"name":"Empresa Exemplo","cnpj":"12345678000199","website":"https://example.com","description":"Empresa de demonstração"}
```
6. A empresa ficará `PENDING` e visível ao criador e ao superadmin. O criador já pode usá-la em sua candidatura.
7. Como superadmin, consulte `GET /api/admin/companies/pending` e aprove com `PATCH /api/admin/companies/{id}/approve`.
8. Como outro usuário, a empresa aprovada aparecerá em `GET /api/companies`.
9. Crie candidatura em `POST /api/applications`:
```json
{
  "companyId": 1,
  "jobTitle": "Desenvolvedor Java",
  "salary": 5000.00,
  "jobUrl": "https://example.com/vaga",
  "description": "Vaga backend",
  "appliedAt": "2026-11-05"
}
```
10. Mova a candidatura com `PATCH /api/applications/{id}/stage`:
```json
{"stageId":2,"notes":"Entrevista técnica agendada."}
```
11. Consulte `GET /api/applications/{id}/history`, `/notes`, `/api/dashboard/summary` e `/api/dashboard/status-distribution`.

## Rotas

### Públicas
- `POST /api/auth/register`
- `POST /api/auth/login`
- `POST /api/auth/password-reset/request`
- `POST /api/auth/password-reset/confirm`
- `POST /api/auth/me/email/confirm`

### Autenticadas
- `GET /api/auth/me`
- `PUT /api/auth/me/name`
- `POST /api/auth/me/email/request`
- `/api/companies` (GET, POST)
- `/api/companies/{id}` (GET, PUT, DELETE)
- `/api/stages` (GET)
- `/api/stages/{id}` (GET)
- `/api/applications` (GET, POST)
- `/api/applications/{id}` (GET, PUT, DELETE)
- `/api/applications/{id}/stage` (PATCH)
- `/api/applications/{id}/history` (GET)
- `/api/applications/{id}/notes` (GET, POST)
- `/api/dashboard/summary`
- `/api/dashboard/status-distribution`

### Somente SUPER_ADMIN
- `GET /api/admin/stages`
- `PUT /api/admin/stages/{id}`
- `PATCH /api/admin/stages/reorder`
- `PATCH /api/admin/stages/{id}/deactivate`
- `PATCH /api/admin/stages/{id}/activate`
- `GET /api/admin/companies`
- `GET /api/admin/companies/pending`
- `PATCH /api/admin/companies/{id}/approve`
- `PATCH /api/admin/companies/{id}/reject`

## Observações e limitações desta primeira versão

- A lista de candidaturas está pronta para receber filtros/paginação em uma próxima iteração; nesta entrega retorna a lista do usuário.
- A normalização de nome e CNPJ evita duplicatas já aprovadas, mas não substitui uma rotina robusta de deduplicação/fuzzy matching.
- As etapas são compartilhadas e administradas pelo superadmin.
- CNPJ é opcional. A validação de dígitos verificadores e unicidade global pode ser adicionada em seguida.
- Para produção, revisar CORS, segredo JWT, política de senha, rate limiting, logs e estratégia de backup.
- A edição de empresa rejeitada a reenvia para `PENDING`; empresa aprovada não pode ser editada diretamente.

## Estrutura de pacotes

O projeto usa uma estrutura por camada, diretamente em `com.jobtracker`, sem
subpacotes por dominio:

```text
com.jobtracker
|-- controller  # Todos os controllers REST
|-- service     # Servicos de negocio, JWT e carregamento de usuarios
|-- repository  # Todos os repositorios Spring Data
|-- dto         # Contratos de entrada e saida, um record por arquivo
|-- entity      # Todas as entidades JPA
|-- enums       # Perfis e status
|-- config      # Configuracao de seguranca e bootstrap
|-- security    # Filtro de autenticacao JWT
|-- exception   # Tratamento global de excecoes
`-- JobTrackerApplication.java
```

Os controllers delegam as regras de negocio e consultas aos services. Os DTOs
preservam seus campos JSON e validacoes. A reorganizacao de pacotes preserva
rotas, metodos HTTP, transacoes e regras de seguranca, sem alterar o banco.

Os testes de regressao em `ApiRegressionTests` cobrem JWT, permissoes administrativas,
isolamento por usuario, validacao, candidaturas, historico, notas e dashboard.
Execute com `.\mvnw.cmd test`. Os comandos completos estão na seção "Verificações e testes".

## Verificações e testes

Os comandos abaixo são os mesmos do pipeline (`.github/workflows/ci.yml`). Execute na pasta `backend`
(no Linux ou macOS, troque `.\mvnw.cmd` por `./mvnw`):

```powershell
.\mvnw.cmd spotless:check          # conferir formatação Java
.\mvnw.cmd spotless:apply          # aplicar a formatação
.\mvnw.cmd test                    # testes H2, sem Docker
.\mvnw.cmd verify                  # testes H2 + PostgreSQL, com Docker em execução
.\mvnw.cmd -DskipITs verify        # ciclo completo sem os testes PostgreSQL
```

Os testes PostgreSQL (`*IT.java`) usam o Testcontainers com PostgreSQL 16.4. Cada classe cria um
container efêmero, em um banco separado do `docker-compose`, com dados fictícios. Eles cobrem banco vazio,
atualização V1→V6 com dados antigos, exclusão lógica, imagem de perfil, isolamento entre usuários e
candidatura em etapa desativada.

A versão do Testcontainers é fixada em `pom.xml` (propriedade `testcontainers.version`). A versão 1.20.x,
trazida pelo Spring Boot 3.4.5, não funciona com o Docker Engine 29.
