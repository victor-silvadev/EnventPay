# EventPay Backend

API do EventPay criada com Java 21, Spring Boot e PostgreSQL.

## Requisitos

- JDK 21
- Docker Desktop com Docker Compose

O Maven Wrapper (`mvnw.cmd`) ja esta incluido; nao e necessario instalar Maven globalmente.

## Executar localmente

No PowerShell, na pasta `Backend`:

```powershell
docker compose up -d
.\mvnw.cmd spring-boot:run
```

O PostgreSQL fica disponivel somente na maquina local, na porta `5437` (mapeada para a porta `5432` do container). A aplicacao usa os valores locais de desenvolvimento definidos em `docker-compose.yml` e `src/main/resources/application.properties`. Eles nao devem ser usados fora do ambiente local.

Para executar os testes:

```powershell
.\mvnw.cmd test
```

## Verificacao da API

Com a aplicacao em execucao, consulte `GET http://localhost:8080/api/health`. Uma resposta `200 OK` com `{"status":"UP"}` indica que a API esta acessivel.

Erros da API usam uma resposta JSON padronizada com horario UTC, codigo HTTP, mensagem, caminho requisitado e detalhes de validacao quando aplicavel.

## Organizadores e eventos

As tabelas de organizadores e eventos sao criadas e atualizadas pelo Flyway quando a aplicacao inicia. O documento do organizador deve ser informado somente com numeros (11 digitos para CPF ou 14 para CNPJ).

- `POST /api/organizers`: cadastra um organizador.
- `GET /api/organizers` e `GET /api/organizers/{id}`: consulta organizadores.
- `POST /api/events`: cadastra um evento ou servico vinculado a um organizador.
- `GET /api/events` e `GET /api/events/{id}`: consulta eventos e servicos.

O cadastro de evento exige um preco base e pelo menos uma informacao de duracao ou capacidade. Os precos promocional e VIP sao opcionais; quando informados, o promocional deve ser menor que o base e o VIP deve ser maior. Se o status nao for enviado, o evento comeca como `ATIVO`.

Para parar o banco:

```powershell
docker compose down
```

O volume `eventpay-postgres-data` preserva os dados entre reinicializacoes. Para apagar os dados locais, use `docker compose down -v`.
