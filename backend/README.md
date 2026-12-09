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

## Currículos

No menu da imagem de perfil, **Meu currículo** abre `/curriculo`. O usuário informa
e revisa os dados, salva uma versão, confere o PDF e aprova explicitamente o
conteúdo antes de exportar PDF ou DOCX. Somente nome e e-mail da conta são
preenchidos inicialmente; experiências e habilidades nunca são inferidas de
candidaturas. Seções vazias são omitidas.

O preenchimento é dividido em oito etapas, com formulários separados: dados
pessoais, resumo, experiências, formação, habilidades, idiomas, projetos e
certificações, e revisão. É possível voltar às etapas sem perder o rascunho;
o salvamento definitivo ocorre na revisão.

Cada experiência é enviada em `experiences`, com `company`, `role`, `startDate`
(AAAA-MM-DD), `endDate`, `current` e `description`. Empresa, cargo e início são
obrigatórios. Para emprego atual, envie `current: true` e `endDate: null`;
caso contrário, informe término igual ou posterior ao início. São permitidas
até 30 experiências. A migração V10 cria `resume_experiences`: cada registro tem
chaves estrangeiras para o usuário e para a versão do currículo e mantém sua
ordem de apresentação. As experiências são lidas dessa tabela, sem duplicação
do conteúdo no JSON da versão. Novas revisões criam novos registros e preservam
as experiências e os arquivos das versões anteriores.

Textos livres de experiências das versões antigas continuam disponíveis para
revisão. Eles não são divididos automaticamente em cargos ou empresas. Ao
recadastrá-los como experiências individuais, remova o texto antigo na etapa de
experiências para evitar duplicação no documento.

Formação e habilidades também são cadastradas por itens, com botões para
adicionar e remover registros. `educations` contém `institution`, `course`,
`level`, `status`, `startDate` e `endDate`. Nível e situação são selecionados
explicitamente. As situações aceitas são `Em andamento`, `Concluído` e
`Interrompido`; formação em andamento não recebe término. Nos demais casos,
o término deve ser igual ou posterior ao início. Até 30 formações são aceitas.

`skills` contém até 100 itens com `name`, `category` e `level`. Nome é obrigatório;
categoria e nível podem ser omitidos ou enviados vazios. Categorias: `Técnica`,
`Comportamental`, `Ferramenta` e `Outra`. Níveis: `Básico`, `Intermediário`,
`Avançado` e `Especialista`. Nenhuma proficiência é escolhida automaticamente.

A migração V11 cria `resume_educations` e `resume_skills`, com relações ao usuário
e à versão, posição de apresentação e validações de domínio. Os três tipos de
itens são persistidos nas suas tabelas, na mesma transação da versão, e não são
duplicados no JSON. Novas revisões preservam todos os registros e arquivos
anteriores. Textos livres antigos de experiência, formação e habilidades aparecem
somente para consulta nas etapas, com uma ação explícita para removê-los da nova
revisão após recadastrá-los. O sistema não tenta interpretar ou dividir esses textos.

Idiomas e projetos/certificações seguem o mesmo cadastro incremental. A migração
V12 cria `resume_languages` e `resume_projects`, com vínculos ao usuário e à versão
e posição de apresentação. A transação de salvamento persiste todos os tipos de
itens nas tabelas correspondentes; o JSON da versão mantém essas listas vazias.

`languages` aceita até 30 registros com `name` e `proficiency`, ambos obrigatórios.
A proficiência deve ser escolhida entre `Básico`, `Intermediário`, `Avançado`,
`Fluente` e `Nativo`; não há seleção automática.

`projects` aceita até 30 registros. `name` e `type` são obrigatórios; `type` deve
ser `Projeto` ou `Certificação`. `organization`, `description`, `url` e `date` são
opcionais. `date` usa AAAA-MM-DD e representa a conclusão do projeto ou a emissão
da certificação. Links devem ser URLs HTTP/HTTPS completas e permanecem clicáveis
no PDF e no DOCX. Textos antigos dessas seções permanecem disponíveis para
consulta e remoção explícita da nova revisão, sem conversão automática.

Ao selecionar uma versão, os campos ficam disponíveis para edição. **Salvar
alterações** atualiza essa mesma versão, incluindo nome, registros e arquivos PDF
e Word, mantendo seu ID e sua data de criação. O salvamento aprova automaticamente
o conteúdo atualizado e a exportação fica disponível após salvar.

**Criar nova versão** preenche um rascunho com os dados da versão mais recente
buscada na API, mesmo quando uma versão antiga está selecionada. O rascunho só é
persistido ao salvar, inclusive se os dados forem mantidos sem alterações.
As demais versões permanecem preservadas. Os nomes `curriculo-v{id}.pdf` e
`curriculo-v{id}.docx`, as rotas e o cabeçalho `X-Resume-Version` identificam a
versão. A migração V9 cria `resume_versions` sem alterar os dados existentes.

Rotas autenticadas, restritas ao titular (inclusive para administradores):

- `GET /api/resumes`: versões do usuário, da mais recente para a mais antiga.
- `POST /api/resumes`: salva os dados e gera ambos os arquivos, verificando sua
  extração de texto antes de persistir. Aceita `?name=Currículo%20Java` para definir
  um nome opcional de até 100 caracteres. O nome é devolvido em `name` nas versões;
  nomes vazios são tratados como ausentes. A migração V13 adiciona essa coluna sem
  alterar os nomes das versões antigas.
- `PUT /api/resumes/{id}`: atualiza a versão do usuário com o mesmo corpo e parâmetro
  `name` usados no cadastro. Substitui os registros e regenera ambos os arquivos na
  mesma transação, sem criar outra versão. Versões de outras contas retornam 404.
- `GET /api/resumes/{id}/preview`: PDF da versão salva para revisão.
- `POST /api/resumes/{id}/approve`: rota idempotente mantida para compatibilidade;
  a interface não precisa chamá-la, pois a aprovação ocorre no salvamento.
- `GET /api/resumes/{id}/export/pdf` e `/export/docx`: arquivos da versão salva,
  disponíveis imediatamente após o salvamento.
- `GET /api/resumes/templates`: modelos disponíveis, com `id`, `name` e arquivo
  de referência (`source`). A prévia e as duas rotas de exportação aceitam
  `?template=azul|classico|centralizado|ats`. IDs desconhecidos retornam 400.

Não há bloqueio de criação por aprovação pendente. A migração V14 preenche
`approved_at` das versões antigas ainda pendentes com a data do salvamento,
preservando as aprovações já existentes e liberando também sua exportação.

Na interface, **Exportar Currículo** abre uma janela com seleção do modelo,
prévia e botões para PDF e Word. Os quatro layouts são adaptações dos PDFs em
`src/main/resources/resume-templates`: cabeçalho azul, clássico, centralizado e
ATS. Apenas os dados da versão são inseridos nos arquivos; fotos, informações
pessoais e marcas dos PDFs de referência não são copiados. O catálogo e os
parâmetros de cada layout ficam em `ResumeTemplates`. Modelos cujo arquivo de
referência estiver ausente não são oferecidos. Sem `template`, a API continua
retornando os arquivos originais armazenados com a versão; com `template`, gera
os documentos a partir dos dados salvos da versão selecionada.

O corpo do cadastro contém `name`, `email`, `phone`, `location`, `links` (até oito
URLs HTTP/HTTPS) e `sections`. Cada seção contém `title`, `content` e
`pageBreakBefore`. Os títulos aceitos são Resumo, Experiência profissional,
Formação, Habilidades, Idiomas e Projetos e certificações. Nome e e-mail são
obrigatórios. Campos opcionais devem ser enviados como strings ou listas vazias.

O modelo A4 usa texto selecionável, fonte incorporada no PDF e links clicáveis.
Ambos os formatos seguem o mesmo plano de linhas e quebras de página, incluindo
quebras solicitadas por seção. O DOCX usa Liberation Sans; a renderização em
editores pode variar caso a fonte seja substituída. Caracteres sem glifo no
modelo são rejeitados em vez de serem descartados silenciosamente.

`ResumeTests` cobre extração de texto, acentos, links, quebra de linha e de página,
paginação automática, aprovação, imutabilidade e isolamento entre contas.
O teste gera amostras e imagens de revisão em `target/resume-review`.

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

## Dados pessoais, retenção e exclusão

Esta seção define a política técnica do JT-029. Os valores marcados como **proposta** ainda não foram confirmados pelo dono do produto. A revisão jurídica (LGPD, Lei 13.709/2018) é dependência externa e não substitui esta definição.

Enquanto esta política não estiver aprovada, não receba currículos nem envie dados a IA externa.

Status: implementada no backend (exportação, exclusão com carência, purga e reaplicação após restauração) e no frontend (perfil e página de cancelamento). Os prazos estão em `RetentionPolicy`, e os testes em `AccountRetentionTests` e `ApiRegressionTests`.

### Inventário de dados

| Dado | Onde fica | Finalidade | Retenção |
| --- | --- | --- | --- |
| Nome, e-mail, perfil de acesso e data de criação | `users` | conta e login | enquanto a conta existir |
| Senha | `users.password`, em hash bcrypt | autenticação | substituída a cada troca; apagada com a conta |
| Imagem de perfil | `users.profile_image`, PNG em base64 (até 512 KB) | exibição no perfil | substituída ao trocar; apagada com a conta |
| Tokens de recuperação e troca de e-mail | `password_reset_tokens` e `email_change_tokens` (hash e novo e-mail) | recuperação de senha e confirmação de e-mail | expiram em 30 minutos; são apagados 7 dias após a expiração pela rotina de retenção (**proposta**, ainda sem confirmação do dono) |
| Candidaturas (cargo, salário, URL, descrição, datas) | `job_applications` | objeto principal do produto | exclusão lógica (`deleted_at`) e eliminação definitiva após 365 dias |
| Histórico de etapas | `application_history` | registro das mudanças de etapa | segue a candidatura |
| Observações | `application_notes` | anotações do usuário | eliminadas na hora ao excluir a observação; seguem a candidatura na exclusão da conta |
| Empresas (nome, CNPJ, site, descrição, criador, revisor, notas de revisão) | `companies` | catálogo compartilhado após aprovação | ver "Vínculos compartilhados" abaixo |
| Sessão | `sessionStorage` do navegador, que inclui a imagem de perfil | manter o login na aba | removida ao sair, ao receber 401 ou ao fechar a aba |
| Token JWT | cabeçalho `Authorization` | autenticação | 24 horas; deixa de valer se a senha for trocada ou se a conta entrar em carência de exclusão |
| Endereço IP | somente em memória, no limitador de taxa, com chave em SHA-256 | proteção contra abuso | janela de 1 hora; não é gravado em banco |
| E-mails transacionais | provedor de e-mail (Mailpit em desenvolvimento) | recuperação e confirmação | conforme o provedor; a aplicação não guarda cópia |

Os logs da aplicação não registram e-mail, senha ou token. A retenção dos logs fica a cargo da infraestrutura (proposta: 30 dias).

Documentos futuros, como currículos e comprovantes, ainda não existem. Quando forem implementados, devem ficar fora da tabela `users`, em armazenamento privado, acessíveis só pelo titular e com as mesmas regras de exclusão. Não devem ser enviados a IA externa sem consentimento específico e contrato com o operador.

### Retenção e backups

- Dados ativos ficam guardados enquanto a conta existir.
- Registros excluídos logicamente (candidaturas e empresas pendentes ou rejeitadas) são eliminados definitivamente após 365 dias pela `RetentionService`, executada todo dia às 03:00. O horário pode ser alterado por `app.retention.cron`.
- Contas em exclusão ficam em carência de 30 dias antes da eliminação definitiva, também pela `RetentionService`.
- Backups são rotacionados em 90 dias, criptografados e com acesso restrito. O volume Docker `jobtracker_data` não é backup.
- Um backup antigo pode trazer de volta dados já excluídos. Por isso, ao fim da carência, a conta é registrada em `account_erasures` (somente identificador e data). A rotina de retenção reaplica a exclusão sempre que uma conta registrada reaparece no banco, por exemplo após uma restauração. Esses registros são apagados 90 dias depois, prazo em que os backups anteriores à exclusão já foram rotacionados.
- Ao restaurar um backup, preserve a tabela `account_erasures` do ambiente atual (copie-a antes e reinsira-a depois). Um backup anterior não contém as exclusões feitas após a data dele.

### Exportação pelo titular

- Rota: `POST /api/auth/me/export` com `{"password":"..."}`, autenticada pelo token do próprio usuário. Responde um ZIP (`application/zip`, `Cache-Control: no-store`) com nome `jobtracker-dados-AAAA-MM-DD.zip`.
- Restrita ao titular: a consulta usa apenas o usuário do token. Nenhuma rota exporta dados de outro usuário, nem para SUPER_ADMIN. A exportação não é enviada por e-mail.
- Conteúdo: perfil e imagem, candidaturas (inclusive as excluídas ainda não eliminadas, marcadas como tal), histórico, observações e empresas criadas pelo usuário. Não inclui senha, hash, tokens nem dados de outros usuários.
- Formato: `dados.json` completo, um CSV por tipo de registro (`candidaturas.csv`, `historico.csv`, `observacoes.csv`, `empresas.csv`, separador `;`, UTF-8 com BOM) e `LEIA-ME.txt`, entregues juntos em um ZIP gerado na hora, sem arquivo guardado no servidor.
- Confirmação: senha atual. Cada tentativa conta no limite de 5 por hora por conta, no mesmo espírito da troca de senha.

### Exclusão da conta

- Rota: `DELETE /api/auth/me` com `{"password":"...","confirmation":"EXCLUIR"}`, responde `202` com a mensagem. A interface pede a senha atual e que o usuário digite `EXCLUIR`. A API compara a palavra exatamente; a interface remove espaços nas bordas antes de enviar.
- Carência de 30 dias: a conta fica bloqueada. O login responde `409` orientando o cancelamento, e o token JWT deixa de valer (filtro `JwtAuthenticationFilter`). O e-mail continua reservado durante a carência.
- Um e-mail traz o link `/cancelar-exclusao?token=...`. O token é guardado apenas como hash, com o mesmo padrão da recuperação de senha. `POST /api/auth/me/deletion/cancel` com `{"token":"..."}` (rota pública) reativa a conta, e só vale até o fim da carência.
- Durante a carência, pedidos de recuperação de senha da conta não geram e-mail, e os tokens pendentes são invalidados na solicitação de exclusão.
- Ao fim da carência, a rotina de retenção elimina o titular dentro de uma transação: candidaturas com histórico e observações, empresas pendentes ou rejeitadas criadas pelo titular (exceto as que outra conta ainda usa), tokens e, por fim, o usuário. Se a rotina falhar, a transação é desfeita e a conta é tratada na execução seguinte.
- Empresas aprovadas criadas pelo titular permanecem, com `created_by` nulo, e a interface mostra "Conta excluída". A migração V8 torna a coluna anulável, e `CompanyService` e `ApplicationService` tratam o criador nulo.
- `reviewed_by` fica nulo nas revisões feitas pela conta excluída.
- Um SUPER_ADMIN não pode excluir a própria conta enquanto for o único SUPER_ADMIN.

### Exclusão lógica e eliminação definitiva

| Ação | Efeito imediato | Eliminação definitiva |
| --- | --- | --- |
| Excluir candidatura | sai das listas e dos totais; as linhas permanecem no banco | após 365 dias; backups em até 90 dias |
| Excluir empresa pendente ou rejeitada | sai das listas | após 365 dias; backups em até 90 dias |
| Excluir observação | eliminada na hora | backups em até 90 dias |
| Excluir conta | conta bloqueada e sessão encerrada; cancelável por e-mail durante 30 dias | dados pessoais eliminados ao fim da carência; backups em até 90 dias |

Textos sugeridos para a interface:

- Excluir candidatura: "A candidatura sai das listas e dos totais. Ela fica guardada por até 365 dias e depois é apagada do banco. Cópias de backup são apagadas conforme a rotação, em até 90 dias."
- Excluir conta: "Sua conta será bloqueada agora e os dados pessoais serão apagados em 30 dias. Até lá, você pode cancelar pelo link enviado ao seu e-mail. Empresas aprovadas que você cadastrou continuam disponíveis para outros usuários, sem identificar você."

### Vínculos compartilhados

- Etapas: catálogo global sem dado pessoal; não são apagadas com a conta.
- Empresas aprovadas: usadas por outros usuários; ficam sem criador identificado após a exclusão.
- Candidaturas: sempre de um único usuário; nunca são compartilhadas.
- Histórico e observações: sempre ligados às candidaturas do próprio usuário.

### Riscos observados e pendências

- O console H2 (`/h2-console/**`) está liberado sem autenticação no perfil padrão. Desative-o fora de desenvolvimento.
- O `application.yml` traz o superadmin `Admin123!` e um segredo JWT padrão. Defina ambos por variável de ambiente em produção.
- Não há rotina de backup no repositório. A reaplicação das exclusões após uma restauração depende de a tabela `account_erasures` ser preservada, como descrito acima.
- As dependências JT-004 e JT-011 não estão descritas no repositório e precisam ser confirmadas antes de fechar o cartão.

Decisões registradas:

1. Eliminação definitiva de registros excluídos logicamente: 365 dias.
2. Rotação de backups: 90 dias.
3. Exclusão de conta: carência de 30 dias, com cancelamento por e-mail.
4. Confirmação da exclusão: senha atual e a palavra `EXCLUIR`.
5. Formato da exportação: JSON e CSV.

Ainda pendentes (propostas):

6. Purga de tokens expirados: 7 dias após a expiração. Implementada na `RetentionService` com esse valor; falta a confirmação do dono do produto.
7. Retenção de logs: 30 dias. Não implementada no código; depende da configuração da infraestrutura.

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
- `POST /api/auth/me/deletion/cancel`

### Autenticadas
- `GET /api/auth/me`
- `PUT /api/auth/me/name`
- `POST /api/auth/me/email/request`
- `POST /api/auth/me/export`
- `DELETE /api/auth/me`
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
