# Roomflow — Microsserviços

[![API tests](https://github.com/pedrobuzolin/roomflow-microsservicos/actions/workflows/api-tests.yml/badge.svg)](https://github.com/pedrobuzolin/roomflow-microsservicos/actions/workflows/api-tests.yml)

API de reserva de salas, migrada de um [monólito](https://github.com/pedrobuzolin/roomflow) para uma arquitetura de microsserviços com Java e Spring Boot. Cada serviço tem seu próprio repositório e seu próprio banco, e este repositório central reúne todos como submódulos e sobe o conjunto com um único comando.

A API é protegida com **Spring Security e JWT**, com perfis `ADMIN` e `USER`, regra de "dono do recurso" e login por senha ou com **GitHub (OAuth2)**. A criação de reservas publica **eventos assíncronos** no **RabbitMQ** e no **Kafka**, consumidos por um serviço próprio com idempotência por `eventId`. Os testes de integração rodam contra PostgreSQL, RabbitMQ e Kafka reais, em containers (Testcontainers).

## Arquitetura

```mermaid
flowchart LR
    Cliente([Cliente])
    GitHub([GitHub])
    Usuarios["usuarios-ms :8082<br/>emite o JWT"]
    Salas["salas-ms :8083"]
    Reservas["reservas-ms :8084"]
    Notif["notificacoes-ms"]
    Rabbit{{RabbitMQ}}
    Kafka{{Kafka}}
    DBU[(roomflow_usuarios)]
    DBS[(roomflow_salas)]
    DBR[(roomflow_reservas)]
    DBN[(roomflow_notificacoes)]

    Cliente -->|"login (senha ou GitHub)"| Usuarios
    Usuarios <-->|OAuth2| GitHub
    Cliente -->|JWT| Salas
    Cliente -->|JWT| Reservas
    Reservas -->|"HTTP + JWT repassado"| Salas
    Reservas -->|"HTTP + JWT repassado"| Usuarios
    Reservas -->|ReservaCriada| Rabbit
    Reservas -->|ReservaRegistrada| Kafka
    Rabbit --> Notif
    Kafka --> Notif
    Usuarios --> DBU
    Salas --> DBS
    Reservas --> DBR
    Notif --> DBN
```

| Serviço | Responsabilidade | Repositório | Porta | Banco (porta no host) |
|---|---|---|---|---|
| usuarios-ms | Cadastro e anonimização de usuários, login (senha e GitHub) e emissão do JWT | [roomflow-usuarios-ms](https://github.com/pedrobuzolin/roomflow-usuarios-ms) | 8082 | `roomflow_usuarios` (5433) |
| salas-ms | Cadastro, ativação e desativação de salas | [roomflow-salas-ms](https://github.com/pedrobuzolin/roomflow-salas-ms) | 8083 | `roomflow_salas` (5434) |
| reservas-ms | Reservas, cancelamento, salas disponíveis e publicação dos eventos de reserva | [roomflow-reservas-ms](https://github.com/pedrobuzolin/roomflow-reservas-ms) | 8084 | `roomflow_reservas` (5435) |
| notificacoes-ms | Consome os eventos de reserva: notificação (RabbitMQ) e análise (Kafka). Não expõe API | [roomflow-notificacoes-ms](https://github.com/pedrobuzolin/roomflow-notificacoes-ms) | — | `roomflow_notificacoes` (5436) |

Infraestrutura: RabbitMQ (porta 5672, painel de administração em 15672) e Kafka (porta 29092 no host). Portas reservadas para as próximas etapas: gateway 8080 e Eureka 8081.

## Tecnologias

Java 26 · Spring Boot 4.1 · Spring Data JPA · Spring Security (OAuth2 Resource Server e OAuth2 Client) · JWT (HS256) · BCrypt · Flyway · PostgreSQL 17 · OpenFeign · RabbitMQ (Spring AMQP) · Apache Kafka (Spring for Apache Kafka) · Docker e Docker Compose · JUnit 5, Mockito e Testcontainers · springdoc-openapi (Swagger UI) · REST Assured · GitHub Actions

## Como rodar

Requisitos: Docker e Docker Compose.

### 1. Clonar o repositório

```bash
git clone --recurse-submodules https://github.com/pedrobuzolin/roomflow-microsservicos.git
cd roomflow-microsservicos
```

Se clonou sem `--recurse-submodules`, rode `git submodule update --init`.

### 2. Definir as variáveis de ambiente

As configurações sensíveis (senhas, segredo do JWT e credenciais do GitHub) não ficam no repositório. Defina-as como **variáveis de ambiente do sistema**: o Docker Compose as lê do ambiente do terminal em que você roda o comando.

**Windows (PowerShell)**

```powershell
setx DB_USER "roomflow"
setx DB_PASSWORD "troque-esta-senha"
setx JWT_SECRET "troque-por-um-segredo-com-no-minimo-32-caracteres"
setx ADMIN_EMAIL "admin@roomflow.local"
setx ADMIN_SENHA "troque-a-senha-do-admin"

# opcionais (login com GitHub)
setx ROOMFLOW_GITHUB_CLIENT_ID "seu-client-id"
setx ROOMFLOW_GITHUB_CLIENT_SECRET "seu-client-secret"
```

O `setx` só vale para terminais abertos **depois** dele, então feche e abra o PowerShell antes de continuar. Para valer apenas no terminal atual, use `$env:JWT_SECRET = "valor"`. Também é possível cadastrar pelo painel *Editar as variáveis de ambiente do sistema*.

Para gerar um `JWT_SECRET` aleatório no PowerShell:

```powershell
$b = New-Object byte[] 48; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

**Linux e macOS** (valem só para o terminal atual)

```bash
export DB_USER=roomflow
export DB_PASSWORD=troque-esta-senha
export JWT_SECRET=$(openssl rand -base64 48)
export ADMIN_EMAIL=admin@roomflow.local
export ADMIN_SENHA=troque-a-senha-do-admin

# opcionais (login com GitHub)
export ROOMFLOW_GITHUB_CLIENT_ID=seu-client-id
export ROOMFLOW_GITHUB_CLIENT_SECRET=seu-client-secret
```

O RabbitMQ e o Kafka não pedem configuração: as credenciais do RabbitMQ (`roomflow`/`roomflow`) são de desenvolvimento e já vêm no compose.

### 3. Subir os serviços

```bash
docker compose up --build
```

A primeira execução baixa as imagens do RabbitMQ e do Kafka, então demora mais. Ao subir, o Flyway cria as tabelas de cada banco e o usuarios-ms cria o primeiro administrador. Para encerrar: `docker compose down` (acrescente `-v` para apagar os dados).

### Referência das variáveis

Os nomes precisam ser exatamente estes. Um nome diferente não é encontrado: o serviço usa o valor padrão ou falha na subida.

| Variável | Usada por | Descrição |
|---|---|---|
| `DB_USER`, `DB_PASSWORD` | todos os serviços e os bancos | Credenciais do PostgreSQL |
| `JWT_SECRET` | usuarios-ms, salas-ms e reservas-ms | Segredo de assinatura do JWT. Mínimo de 32 caracteres e **idêntico nos três serviços**. Gere um com `openssl rand -base64 48` |
| `ADMIN_EMAIL`, `ADMIN_SENHA` | usuarios-ms | Primeiro administrador, criado na subida se ainda não existir. Sem elas, nenhum admin é criado |
| `ROOMFLOW_GITHUB_CLIENT_ID`, `ROOMFLOW_GITHUB_CLIENT_SECRET` | usuarios-ms | Credenciais do OAuth App do GitHub. Opcionais: sem elas, só o login com GitHub fica indisponível |
| `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | RabbitMQ, reservas-ms e notificacoes-ms | Opcionais. Padrão de desenvolvimento: `roomflow` e `roomflow` |

Não defina `RABBITMQ_HOST` nem `KAFKA_BOOTSTRAP_SERVERS` como variáveis do sistema. O compose já informa os endereços corretos para dentro da rede (`rabbitmq` e `kafka:9092`), e um valor global quebraria a execução dos serviços pela IDE, onde esses nomes não existem (lá valem `localhost` e `localhost:29092`).

## Autenticação e autorização

O **usuarios-ms é o único emissor de tokens**. Salas e reservas só validam o token recebido, sem consultar o usuarios-ms e sem guardar sessão (*stateless*).

- **Token:** JWT assinado com HS256, emissor `usuarios-ms`, validade de 60 minutos. O `sub` é o id do usuário e a claim `perfil` é `ADMIN` ou `USER`.
- **Login por senha:** `POST /api/v1/auth/login` devolve `{"accessToken": "...", "tokenType": "Bearer", "expiresIn": 3600}`. As senhas são gravadas com BCrypt.
- **Login com GitHub:** devolve o mesmo token (veja a seção seguinte).
- **Perfis:** `POST /api/v1/usuarios` cria sempre um `USER`. O `ADMIN` vem do `ADMIN_EMAIL` e `ADMIN_SENHA` na primeira subida.
- **Chamadas entre serviços:** o reservas-ms repassa o token de quem chamou ao usuarios-ms e ao salas-ms, que aplicam as mesmas regras.

### Quem pode o quê

| Serviço | Rota | Acesso |
|---|---|---|
| usuarios-ms | `POST /api/v1/auth/login`, `POST /api/v1/usuarios` | Público |
| usuarios-ms | `GET /api/v1/usuarios` | ADMIN |
| usuarios-ms | `GET`, `PUT` e `DELETE /api/v1/usuarios/{id}` | ADMIN ou o próprio usuário |
| salas-ms | `GET /api/v1/salas` e `GET /api/v1/salas/{id}` | Qualquer usuário autenticado |
| salas-ms | Criar, editar, ativar e desativar | ADMIN |
| reservas-ms | `POST /api/v1/reservas` | ADMIN, ou USER reservando para si mesmo (`usuarioId` igual ao `sub` do token) |
| reservas-ms | `GET /{id}` e `PATCH /cancelar/{id}` | ADMIN ou dono da reserva |
| reservas-ms | `GET /salas-disponiveis` | Qualquer usuário autenticado |
| reservas-ms | `GET /`, `/ativas` e `/periodo` | ADMIN |

Sem token, ou com token inválido ou expirado, a resposta é **401**. Com token válido e sem permissão, **403**.

## Login com GitHub (OAuth2)

1. No GitHub, abra *Settings → Developer settings → OAuth Apps → New OAuth App*.
2. Em *Homepage URL* use `http://localhost:8082` e em *Authorization callback URL* use `http://localhost:8082/login/oauth2/code/github`.
3. Copie o *Client ID*, gere um *Client secret* (ele só aparece uma vez) e defina ambos como variáveis de ambiente, com os nomes `ROOMFLOW_GITHUB_CLIENT_ID` e `ROOMFLOW_GITHUB_CLIENT_SECRET`. Depois reabra o terminal e rode `docker compose up -d` para o usuarios-ms receber os valores.
4. Com os serviços no ar, abra `http://localhost:8082/oauth2/authorization/github` no navegador (use `localhost`, e não `127.0.0.1`, para a sessão do OAuth acompanhar o retorno).

Depois de autorizar, o navegador recebe o JSON com o token da aplicação. No primeiro acesso o usuário é criado como `USER`, identificado pelo `id` da conta GitHub, com nome do perfil (ou o *login*, se não houver nome) e e-mail `{id}+{login}@users.noreply.github.com`. O GitHub só prova a identidade: quem emite o token continua sendo o usuarios-ms, então salas e reservas não precisam saber que o login veio do GitHub.

## Mensageria

Ao criar uma reserva, o reservas-ms publica dois eventos **depois** de gravá-la no banco, e o notificacoes-ms os consome.

| Evento | Broker | Destino | Para quê | Consumidor |
|---|---|---|---|---|
| `ReservaCriada` | RabbitMQ | exchange `reservas.eventos`, chave `reserva.criada`, fila `notificacoes.reserva-criada` | Processamento imediato, como notificar o usuário | Notificação |
| `ReservaRegistrada` | Kafka | tópico `reservas.registradas` (3 partições, chave = id da sala) | Fluxo para análises e relatórios | Análise |

A **fila** entrega cada mensagem a um consumidor e a remove depois de processada, o que serve a tarefas que precisam acontecer uma vez. O **tópico** é um log retido, que pode ser relido por vários grupos de consumo, o que serve a análises.

Cada evento carrega `eventId`, `versao`, `ocorridoEm` e os dados da reserva. Os consumidores são **idempotentes**: o `eventId` é gravado na mesma transação do efeito, e uma entrega duplicada é ignorada. No RabbitMQ, a mensagem que falha vai para uma fila de mensagens mortas (`notificacoes.reserva-criada.dlq`) em vez de ser reentregue para sempre. Os detalhes estão nos READMEs do [reservas-ms](https://github.com/pedrobuzolin/roomflow-reservas-ms) (produtor) e do [notificacoes-ms](https://github.com/pedrobuzolin/roomflow-notificacoes-ms) (consumidor).

### Para ver funcionando

```bash
docker compose logs -f reservas notificacoes
```

Crie uma reserva (exemplo abaixo). No `reservas` aparecem as duas linhas de publicação, e no `notificacoes` aparecem `[NOTIFICACAO]` e `[ANALISE]`. O painel do RabbitMQ fica em http://localhost:15672 (usuário e senha de desenvolvimento: `roomflow`). Para conferir o que foi gravado:

```bash
docker compose exec db-notificacoes sh -c 'psql -U "$POSTGRES_USER" -d roomflow_notificacoes -c "SELECT reserva_id, mensagem FROM notificacoes; SELECT sala_id, duracao_minutos FROM reservas_analitico;"'
```

Para testar a idempotência, publique duas vezes o mesmo JSON de evento na fila pelo painel do RabbitMQ. A segunda gera `já processado, ignorando a duplicata` no log, e a tabela `notificacoes` continua com uma linha só.

## Documentação da API

Cada serviço publica a própria documentação OpenAPI, sem exigir token:

| Serviço | Swagger UI | JSON OpenAPI |
|---|---|---|
| usuarios-ms | http://localhost:8082/swagger-ui.html | http://localhost:8082/v3/api-docs |
| salas-ms | http://localhost:8083/swagger-ui.html | http://localhost:8083/v3/api-docs |
| reservas-ms | http://localhost:8084/swagger-ui.html | http://localhost:8084/v3/api-docs |

Para testar rotas protegidas: faça login em `POST /api/v1/auth/login`, copie o `accessToken`, clique em **Authorize** e cole o token, sem a palavra `Bearer`.

## Exemplo de uso

```bash
# 1. entrar como administrador (ADMIN_EMAIL e ADMIN_SENHA que você definiu)
ADMIN_TOKEN=$(curl -s -X POST localhost:8082/api/v1/auth/login -H "Content-Type: application/json" \
  -d '{"email":"admin@roomflow.local","senha":"troque-a-senha-do-admin"}' | jq -r .accessToken)

# 2. o admin cria uma sala
curl -X POST localhost:8083/api/v1/salas -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H "Content-Type: application/json" -d '{"nome":"Sala Azul","capacidade":20}'

# 3. uma pessoa se cadastra (rota pública) e faz login. O id vem no header Location
curl -i -X POST localhost:8082/api/v1/usuarios -H "Content-Type: application/json" \
  -d '{"nome":"Maria","email":"maria@email.com","senha":"senha-da-maria"}'
USER_TOKEN=$(curl -s -X POST localhost:8082/api/v1/auth/login -H "Content-Type: application/json" \
  -d '{"email":"maria@email.com","senha":"senha-da-maria"}' | jq -r .accessToken)

# 4. Maria reserva para si mesma (troque usuarioId pelo id do passo 3)
curl -X POST localhost:8084/api/v1/reservas -H "Authorization: Bearer $USER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"salaId":1,"usuarioId":2,"dataInicio":"2030-01-10T09:00:00","dataFim":"2030-01-10T10:00:00"}'

# 5. repetir o mesmo período devolve 409. Reservar para outro usuarioId, ou criar sala
#    com o token da Maria, devolve 403. Sem o header Authorization, 401.
#    O passo 4 também dispara os eventos: veja os logs do reservas e do notificacoes.
```

Sem o `jq`, copie o valor de `accessToken` da resposta do login. Os comandos estão em sintaxe bash: no Windows, rode-os no Git Bash ou no WSL, ou monte as mesmas requisições em um cliente como Postman ou Insomnia.

Erros seguem o padrão `ProblemDetail` (RFC 9457):

```json
{
  "type": "about:blank",
  "title": "Erro na aplicação",
  "status": 409,
  "detail": "A sala já está reservada neste período!",
  "tipoErro": "CONFLITO",
  "timestamp": "2030-01-10T08:55:00Z"
}
```

| Status | Quando |
|---|---|
| 400 | Dados inválidos, sala inativa, período invertido |
| 401 | Token ausente, inválido ou expirado, ou credenciais de login incorretas |
| 403 | Token válido, mas sem permissão (perfil ou dono do recurso) |
| 404 | Recurso inexistente (inclusive usuário inativo) |
| 409 | Conflito: sala já reservada no período, e-mail duplicado, cancelamento inválido |
| 503 | Um serviço necessário (usuarios-ms ou salas-ms) não respondeu |

## Decisões de arquitetura

| Ponto | Decisão | Motivo |
|---|---|---|
| Dados | Um banco por serviço, sem chave estrangeira entre bancos. A reserva guarda apenas `salaId` e `usuarioId`. | Cada serviço é dono dos seus dados e pode evoluir sozinho. Uma FK entre bancos acoplaria os serviços. |
| Conflito de horário | *Exclusion constraint* no PostgreSQL (`btree_gist`), com intervalo semiaberto `[início, fim)` considerando só reservas `ATIVA`. | No monólito, um lock pessimista no código garantia isso. A constraint garante sob concorrência no próprio banco, e reservas consecutivas (10h–10h) são permitidas. A violação vira 409 com mensagem clara. |
| Salas disponíveis | O reservas-ms pede ao salas-ms a lista de salas ativas e subtrai as que têm reserva ativa sobrepondo o período informado. | A disponibilidade depende do período e das reservas, dados que pertencem ao reservas-ms. Um campo `status` na sala não resolveria. |
| Criar reserva | Valida usuário e sala por HTTP síncrono. Usuário: 200 ativo, 404 inexistente ou inativo. Sala: 200 com o campo `ativa`, e o reservas-ms responde 400 se estiver inativa. | Reservas só precisam do estado atual. A sala inativa é uma regra da *operação de reservar*, então o 400 nasce no reservas-ms, não no salas-ms. |
| Desativar sala ou usuário | Pode ser feito com reserva em andamento (ela segue até o fim). Reativar não restaura reservas canceladas. O cancelamento automático das reservas futuras ainda não existe (veja as limitações). | Não bloqueia a operação do dono do dado. O desenho previsto é um evento de desativação que o reservas-ms consome. |
| Usuário removido | É anonimizado (e-mail e nome substituídos, inativo) em vez de apagado, e passa a responder 404. | Preserva o histórico das reservas e atende a motivação de proteção de dados (LGPD). |
| Quem emite o token | Só o usuarios-ms. Salas e reservas são *resource servers* que validam assinatura, emissor e validade. | Um único ponto conhece as credenciais, e os outros serviços continuam sem estado e sem depender do usuarios-ms para cada requisição. |
| Assinatura do JWT | HS256 com segredo compartilhado (`JWT_SECRET`), exigido com pelo menos 32 caracteres. | É o mais simples para um projeto com três serviços. Veja as limitações abaixo. |
| Papel e dono | Regra que depende só do papel fica na rota (salas-ms, em `SecurityConfig`). Regra que depende do dado ("o dono da reserva") fica no método, com `@PreAuthorize`. | Quem deve acessar o quê fica junto do código que conhece o dado. |
| Repasse do token | Um `RequestInterceptor` do Feign copia o `Authorization` de quem chamou o reservas-ms. | Os serviços chamados sabem **quem** está pedindo e aplicam as próprias regras, sem confiar cegamente no reservas-ms. |
| Duas cadeias de filtros | O usuarios-ms tem uma cadeia só para `/oauth2/**` e `/login/oauth2/**` (com sessão curta, necessária para o `state` do OAuth2) e outra *stateless* para a API. | O fluxo OAuth2 precisa de sessão, e o restante da API não. A sessão é invalidada assim que o token é emitido. |
| CSRF | Desligado nas cadeias da API. | A API autentica por header `Authorization` e não por cookie, então não há ataque CSRF a prevenir. |
| Identidade do GitHub | O usuário é identificado pelo `github_id` (único), e não pelo e-mail. | O e-mail do GitHub pode ser privado ou mudar. O id é estável. |
| Dois brokers | RabbitMQ para `ReservaCriada` e Kafka para `ReservaRegistrada`. | Ilustra os dois usos típicos: fila para processamento imediato (cada mensagem tratada uma vez) e log retido para análises (relido por vários grupos). |
| Publicar depois de gravar | O evento só sai depois que a reserva foi confirmada no banco. | Nenhum evento sai para uma reserva que não foi salva. |
| Idempotência | `eventId` mais a tabela `eventos_processados`, na mesma transação do efeito. | A entrega é "pelo menos uma vez". Sem isso, uma duplicata notificaria o usuário duas vezes. Se o efeito falhar, o registro volta junto e a reentrega processa de novo. |
| Chave de partição | Id da sala. | Eventos da mesma sala ficam na mesma partição, na ordem em que foram publicados. |
| Contrato dos eventos | Payload mínimo, com `versao`. O consumidor ignora campos desconhecidos e tem sua própria cópia do contrato. | O produtor pode acrescentar campos sem derrubar os consumidores, e os serviços não compartilham biblioteca. |
| Mensagens com falha | RabbitMQ: vão para a fila de mensagens mortas, sem reentrega. | Uma mensagem inválida não bloqueia a fila nem é reprocessada para sempre. |
| Testes de integração | Testcontainers com PostgreSQL, RabbitMQ e Kafka reais, em classes `*IT` que rodam no `./mvnw verify`. Cada serviço sobe containers descartáveis e aplica as migrations do zero. | Prova o que os testes com mocks não alcançam: a constraint contra o banco, a concorrência, o contrato dos eventos e a idempotência. Um banco de teste fixo teria estado entre execuções e risco de apagar dados reais. |
| Documentação | OpenAPI gerada pelo springdoc em cada serviço, pública. O esquema Bearer vale para todas as rotas, e login e cadastro o removem. | A documentação só descreve a API, e o botão Authorize leva o token para as chamadas feitas pela página. Gerada do código, ela não se desatualiza. |
| Testes de API | Projeto `api-tests/` neste repositório, com REST Assured, rodado contra o compose. | Os `*IT` provam o comportamento por dentro. Estes provam o que um cliente enxerga, passando pelos três serviços reais e pelo repasse do token. |
| Versionamento | Rotas em `/api/v1` em todos os serviços. A evolução do projeto fica nas tags deste repositório. | O número na URL versiona o contrato da API, e não o projeto. |
| Erros | `GlobalExceptionHandler` por serviço, com `ProblemDetail`. Os 401 e 403 do Spring Security passam pelo mesmo handler. | Respostas de erro iguais em todos os serviços, inclusive as de segurança. |
| Comunicação entre serviços | URLs configuráveis por variável de ambiente (`USUARIOS_URL`, `SALAS_URL`) e timeouts de 2s para conexão e 3s para leitura. | Descoberta de serviços (Eureka) e gateway entram depois, sem mudar o código de negócio. |

## Limitações conhecidas

- Desativar uma sala ou um usuário **não cancela** as reservas futuras dele. O desenho previsto é publicar um evento de desativação (por exemplo, `SalaDesativada` e `UsuarioDesativado`) que o reservas-ms consome, o que ainda não foi implementado.
- A publicação dos eventos é "melhor esforço". Se o broker estiver fora do ar, a reserva é criada mesmo assim e o evento é perdido (o erro vai para o log). A solução completa é o padrão *Transactional Outbox*, que grava o evento no banco junto com a reserva e o envia depois.
- A fila do RabbitMQ é declarada pelo notificacoes-ms. Se ele nunca tiver subido, não há fila ligada à exchange e as mensagens de `ReservaCriada` são descartadas. No compose, os dois sobem juntos, então isso só importa ao rodar os serviços separados.
- No Kafka, mensagens que falham repetidamente são registradas em log e puladas (não há fila de mensagens mortas para ele).
- O envio da notificação é simulado (log e registro no banco), sem e-mail real.
- As credenciais do RabbitMQ no compose são de desenvolvimento.
- O segredo do JWT é simétrico e compartilhado: qualquer serviço que o conheça conseguiria assinar tokens. Com chave assimétrica (RS256), só o usuarios-ms assinaria e os outros apenas verificariam.
- Não há *refresh token* nem *logout*. O token vale 60 minutos e não pode ser revogado, inclusive se o usuário for anonimizado nesse intervalo.
- Não há limite de tentativas no login (*rate limit*).
- O login com GitHub responde com o JSON do token, apenas para demonstração. Com um front-end, o token seguiria por redirecionamento.
- Não há vínculo entre a conta de senha e a conta GitHub da mesma pessoa. Quem entra pelos dois caminhos tem dois usuários.
- A anonimização troca nome e e-mail, mas mantém `senha_hash` e `github_id` no registro. O usuário inativo não consegue mais entrar.
- Se usuarios-ms ou salas-ms estiver fora do ar, criar reserva responde 503. Não há retry nem *circuit breaker*.
- A lista de salas disponíveis é paginada em memória no reservas-ms, porque a lista de salas vem de outro serviço. Atende bem a volumes pequenos.
- Cada serviço tem o próprio Swagger UI. Sem gateway, não há uma página única de documentação.
- Os testes de API não verificam o resultado dos consumidores de mensagens, que não têm API. Isso é coberto pelos testes de integração do notificacoes-ms.

## Roadmap

- [x] **Etapa 1** (`v1.0.0`): três microsserviços com banco próprio, REST, comunicação síncrona e Docker Compose
- [x] **Etapa 2** (`v2.0.0`): Spring Security com perfis ADMIN e USER, JWT e regra de dono
- [x] **Etapa 3** (`v2.0.0`): autenticação externa com login pelo GitHub
- [x] **Etapa 4** (`v3.0.0`): mensageria com RabbitMQ (`ReservaCriada`) e Kafka (`ReservaRegistrada`), com idempotência por `eventId`
- [x] **Etapa 5** (`v4.0.0`): testes de integração com Testcontainers (PostgreSQL, RabbitMQ e Kafka reais)
- [x] **Etapa 6** (`v4.0.0`): documentação OpenAPI/Swagger, testes de API e pipeline no GitHub Actions
- [ ] Extras: cancelamento automático por desativação (eventos), Transactional Outbox, Eureka e API Gateway

## Testes

Cada serviço tem dois níveis de teste, dentro da pasta dele:

- **Unitários e de controller** (JUnit 5, Mockito e `@WebMvcTest`, com tokens simulados). Rodam sem Docker:

  ```bash
  ./mvnw test
  ```

- **Integração**, com [Testcontainers](https://testcontainers.com/). Sobem PostgreSQL, RabbitMQ e Kafka reais em containers e ficam em classes `*IT`. Precisam do Docker aberto e rodam junto com os unitários:

  ```bash
  ./mvnw verify
  ```

| Serviço | Unitários e de controller | Integração |
|---|---|---|
| usuarios-ms | 43 | 8 |
| salas-ms | 39 | 3 |
| reservas-ms | 60 | 11 |
| notificacoes-ms | 0 | 6 |
| **Total** | **142** | **28** |

Os testes de integração provam o que os unitários não alcançam:

- **reservas-ms:** a *exclusion constraint* rejeita períodos que se cruzam e aceita reservas consecutivas. Com 10 requisições simultâneas pela mesma sala, só uma reserva é criada. Os eventos publicados no RabbitMQ e no Kafka têm o contrato esperado.
- **notificacoes-ms:** os consumidores gravam o efeito, ignoram duplicatas pelo `eventId`, enviam mensagens inválidas para a DLQ e desfazem o registro de idempotência quando o efeito falha.
- **usuarios-ms:** cadastro, login, emissão e validação do JWT, perfis e regra de dono, contra a API e um banco reais.
- **salas-ms:** as migrations contra o mapeamento do Hibernate e a consulta de salas ativas.

Os testes de integração têm configuração própria (`src/test/resources/application-integration.properties`) e não usam o compose nem as variáveis de ambiente do sistema.

### Testes de API

A pasta `api-tests/` tem 45 testes feitos com [REST Assured](https://rest-assured.io/) que rodam **contra os serviços no ar**, como um cliente de verdade, só por HTTP. Eles passam pelos três serviços ao mesmo tempo (o reservas-ms chama o usuarios-ms e o salas-ms, repassando o token) e cobrem autenticação, perfis, salas, reservas, regra de dono e a documentação OpenAPI.

É um projeto Maven separado, que não faz parte de nenhum serviço. Com o compose no ar (`docker compose up --build -d`) e as variáveis `ADMIN_EMAIL` e `ADMIN_SENHA` definidas (as mesmas do compose):

```bash
mvn -f api-tests/pom.xml test
```

As URLs dos serviços podem ser trocadas com `USUARIOS_URL`, `SALAS_URL` e `RESERVAS_URL`. Cada teste cria os próprios dados (e-mail e sala), então podem rodar mais de uma vez contra o mesmo ambiente.

### Integração contínua

Cada serviço tem um workflow no GitHub Actions que roda `mvn verify` (testes unitários e de integração) a cada push. Este repositório tem outro, que sobe o compose inteiro, espera os serviços publicarem a documentação e roda os testes de API.

## Autor

Pedro Buzolin · [GitHub](https://github.com/pedrobuzolin)
