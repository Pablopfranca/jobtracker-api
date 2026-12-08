# JobTracker Frontend

Aplicação Angular 21 criada com Angular CLI 21.2.29.

## Desenvolvimento

Com Node.js 24.6+ e npm, nesta pasta:

```powershell
npm ci
npm start
```

Abra http://localhost:4200 e mantenha o backend em execução na porta 8080.
O arquivo `proxy.conf.json` encaminha `/api/**` para a API. O serviço em
`src/app/api.ts` centraliza HTTP, sessão e envio do JWT. A sessão fica no
sessionStorage da aba e é removida ao sair ou receber HTTP 401.

O ícone do usuário no canto superior direito oferece “Editar perfil” e “Sair”.
“Editar perfil” abre `/perfil`, onde o usuário consulta nome, e-mail, tipo de conta
e foto, edita o nome e a imagem e solicita a troca de e-mail. O novo endereço
precisa ser confirmado antes de substituir o atual. Nome e foto salvos também
atualizam o cabeçalho e a sessão da aba.

O editor de imagem aceita PNG, JPEG ou WebP de até 5 MB, mostra uma prévia
do recorte central e salva uma versão de 256 × 256 pixels vinculada à conta.
A imagem permanece disponível nos próximos acessos.

A interface inclui cadastro, login, resumo do dashboard, criação, edição e
exclusão lógica de empresas e candidaturas, além da visualização de
candidaturas. A criação usa automaticamente a etapa Candidatura Enviada;
a etapa só pode ser alterada na edição da candidatura.

Contas `SUPER_ADMIN` acessam “Moderação” pela navegação. A tela lista empresas
pendentes, apresenta possíveis equivalentes por nome normalizado ou CNPJ e
permite aprovar ou rejeitar com motivo. A rota e os endpoints administrativos
exigem perfil de superadmin; empresas aprovadas não podem ser editadas
diretamente.

As telas usam rotas independentes: `/` para dashboard e candidaturas e
`/empresas` para cadastrar empresas, com formulários de criação em modais.
As seis etapas são compartilhadas. Somente `SUPER_ADMIN` acessa
`/admin/etapas`, pela opção “Moderação de etapas”, para editar, ordenar,
desativar e reativar etapas. Usuários comuns não têm tela nem cadastro de etapas.

Empresas usam modal para editar e oferecem um botão para acessar o site, quando
preenchido com um endereço válido. Etapas usam modal para editar. Candidaturas
possuem páginas próprias: `/candidaturas/:id` para visualizar e
`/candidaturas/:id/editar` para editar o registro selecionado. Após salvar,
a edição retorna à lista de candidaturas.

A exclusão solicita confirmação e marca o registro como excluído (`deleted_at`).
Empresas e candidaturas excluídas saem das listas e candidaturas excluídas
deixam de compor os totais. Os dados continuam guardados por até 365 dias e
depois são eliminados definitivamente; cópias de backup são descartadas em até
90 dias. Etapas são desativadas com `is_active = false`. Uma candidatura pode
manter sua empresa excluída ou etapa desativada durante a edição, mas esses
registros não ficam disponíveis para novos vínculos.

Somente o criador pode editar ou excluir uma empresa, e empresas aprovadas
permanecem protegidas contra edição e exclusão direta, conforme as regras da API.
Quando a conta do criador é excluída, uma empresa aprovada continua no catálogo
com o criador marcado como “Conta excluída”.

No perfil, a seção “Exportar meus dados” gera um ZIP com JSON e CSV, após
confirmação da senha atual. A seção “Excluir conta” exige senha e a palavra
`EXCLUIR`. A conta entra em carência de 30 dias: o login fica bloqueado e um
e-mail traz o link para cancelar, aberto em `/cancelar-exclusao`. Depois da
carência, os dados pessoais são eliminados.

## Build

```powershell
npm run build
```

Saída: `dist/jobtracker-frontend/browser`. O servidor de produção deve servir
`index.html` para as rotas da SPA e encaminhar `/api` à API. O proxy do CLI
funciona apenas durante `npm start`.
