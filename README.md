# Myck Productivity — API

API REST do **Myck Productivity**, um sistema pessoal para organizar tarefas e metas e medir o tempo de foco.

Eu fiz este projeto para me ajudar a **manter o foco nos estudos e no dia a dia**: anotar o que precisa ser feito,
cronometrar quanto tempo realmente foi dedicado a cada coisa e acompanhar a evolução semana a semana. Ele também
serve como projeto de portfólio para praticar backend em Java na prática.

O front-end (React) fica em um repositório separado: [Productivity-web](https://github.com/Myckamorais/Productivity-web).

- **API publicada:** https://myck-productivity-api.onrender.com
- **Documentação interativa (Swagger):** https://myck-productivity-api.onrender.com/swagger-ui.html

---

## Funcionalidades

- **Conta com login e senha:** cada usuário vê somente os próprios dados. Autenticação por JWT.
- **Esqueci minha senha:** link de uso único por e-mail (Brevo), válido por 30 minutos, guardado só como hash.
- **Alterar senha:** troca logado conferindo a senha atual; trocar a senha (por aqui ou pelo e-mail) derruba as sessões abertas com a antiga.
- **Categorias:** áreas da vida (ex.: estudos, trabalho), com cor própria.
- **Metas:** agrupadores de tarefas com prazo e progresso.
- **Tarefas:** criação, filtros por status, categoria, meta e datas, e paginação.
- **Cronômetro:** iniciar, pausar, retomar e finalizar cada tarefa, com opção de blocos de 15, 30, 45 ou 60 minutos
  e contagem regressiva feita pelo servidor.
- **Dashboard e relatórios:** tempo de foco, tarefas concluídas e categorias mais produtivas, por semana, mês e ano.
- **Calendário:** tarefas e foco organizados por dia.
- **Bot do Telegram:** criar tarefas por mensagem de texto, listar as de hoje e concluí-las pelo celular.

---

## Stack

| Área | Tecnologia |
|---|---|
| Linguagem | Java 25 |
| Framework | Spring Boot 4 (Spring Web MVC, Spring Security, Spring Data JPA) |
| Banco | PostgreSQL 17 (local, em Docker) e PostgreSQL 18 (Neon, em produção) |
| Migrations | Flyway |
| Autenticação | JWT (jjwt) com BCrypt para as senhas |
| Documentação | springdoc-openapi (Swagger UI) |
| Testes | JUnit 5, Mockito, Testcontainers, JaCoCo (cobertura mínima) |
| Infra | Docker, GitHub, Render (API), Neon (banco) |

### Arquitetura

Organização em camadas por funcionalidade:

```
controller  →  service  →  repository  →  PostgreSQL
   (HTTP)      (regras)     (JPA)
```

Erros são padronizados em respostas JSON, e a segurança é feita por filtro JWT com rotas protegidas por padrão.

---

## Como rodar localmente

### Requisitos

- Java 25
- Docker (para o banco de dados)

### Passo a passo

```bash
# 1. Copie o modelo de variáveis e preencha (o arquivo .env não vai para o Git)
cp .env.example .env

# 2. Suba o PostgreSQL
docker compose up -d --wait

# 3. Rode a aplicação
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```

A API sobe em `http://localhost:8080`. Abra `http://localhost:8080/swagger-ui.html` para testar os endpoints.

### Variáveis de ambiente principais

| Variável | Para que serve |
|---|---|
| `DB_NAME`, `DB_PORT`, `DB_USER`, `DB_PASSWORD` | Conexão com o banco local |
| `JWT_SECRET` | Segredo de assinatura do JWT (mínimo de 32 caracteres) |
| `JWT_EXPIRATION_MINUTES` | Validade do token, em minutos (padrão 60) |
| `CORS_ALLOWED_ORIGINS` | Endereços do front que podem chamar a API (padrão `http://localhost:5173`) |
| `TELEGRAM_BOT_TOKEN` | Token do bot. Sem ele, o bot fica desligado e o resto funciona normalmente |
| `BREVO_API_KEY`, `MAIL_FROM_EMAIL` | Envio do e-mail de "esqueci minha senha". Sem eles, o envio fica desligado (no perfil dev o link aparece no log) |
| `FRONTEND_URL` | Endereço do front, usado no link do e-mail (padrão `http://localhost:5173`) |

O arquivo `.env.example` lista todas, com comentários.

---

## Testes

```bash
./mvnw verify                 # testes unitários + integração + cobertura (JaCoCo)
```

- **Unitários:** regras de negócio dos services.
- **Integração:** controllers, segurança e banco reais (com Testcontainers).
- A build falha se a cobertura cair abaixo de **90% das linhas** ou **85% dos ramos**.

---

## Principais endpoints

| Área | Endpoints |
|---|---|
| Autenticação | `POST /auth/register`, `POST /auth/login`, `POST /auth/forgot-password`, `POST /auth/reset-password` |
| Usuário | `GET /users/me`, `PUT /users/me/settings`, `PUT /users/me/password` |
| Categorias | `/categories` (CRUD) |
| Metas | `/goals` (CRUD) |
| Tarefas | `/tasks` (CRUD), `PATCH /tasks/{id}/complete` |
| Cronômetro | `POST /tasks/{id}/start`, `/pause`, `/resume`, `/finish`, `GET /timer` |
| Dashboard e relatórios | `GET /dashboard/today`, `GET /reports`, `GET /calendar` |
| Telegram | `POST /telegram/link-code`, `GET /telegram/link`, `DELETE /telegram/link`, `POST /telegram/webhook` (chamado pelo Telegram) |

Todas as rotas, exceto as de autenticação e o webhook do Telegram, exigem o cabeçalho `Authorization: Bearer <token>`.

---

## Deploy

A API roda na **Render** (plano gratuito, em Docker) com o banco no **Neon** (PostgreSQL gratuito), ambos na região
de Ohio. O passo a passo está em [`docs/deploy.md`](docs/deploy.md), e a configuração está em `render.yaml`
(Blueprint da Render).

Como o plano gratuito "dorme" após 15 minutos sem uso, a primeira chamada pode levar cerca de 1 minuto.

---

## Documentação adicional

- [`docs/deploy.md`](docs/deploy.md): passo a passo do deploy e dos problemas comuns
- [`docs/integracao-telegram.md`](docs/integracao-telegram.md): como o bot do Telegram foi integrado
