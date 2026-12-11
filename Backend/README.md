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

O PostgreSQL fica disponivel somente na maquina local, na porta `5437` (mapeada para a porta `5432` do container). A aplicacao usa os valores locais de desenvolvimento definidos em `docker-compose.yml` e `src/main/resources/application.properties`. Eles nao devem ser usados fora do ambiente local. Para apontar a aplicacao a outro banco, configure `DB_URL`, `DB_USERNAME` e `DB_PASSWORD` como variaveis de ambiente.

Para habilitar o simulador de pagamento no PowerShell durante o estudo:

```powershell
$env:PAYMENT_SIMULATOR_ENABLED = "true"
.\mvnw.cmd spring-boot:run
```

O simulador vem desativado por padrao. Feche o terminal ou execute `$env:PAYMENT_SIMULATOR_ENABLED = "false"` para desabilita-lo novamente.

O webhook manual exige uma chave secreta configurada no backend. Para desenvolvimento local, defina uma chave longa antes de iniciar a aplicacao:

```powershell
$secretBytes = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($secretBytes)
$env:PAYMENT_WEBHOOK_SECRET = [Convert]::ToBase64String($secretBytes)
.\mvnw.cmd spring-boot:run
```

Envie essa chave no cabecalho `X-Webhook-Secret` ao chamar `POST /api/payments/webhook`. Nao coloque a chave no frontend, pois ela ficaria visivel para qualquer pessoa que acessar o site. Sem uma chave configurada, o endpoint manual fica indisponivel. O simulador interno continua funcionando porque processa a confirmacao dentro do backend.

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

## Clientes, carteira e cartoes ficticios

- `POST /api/customers`: cadastra um cliente com chave PIX unica e carteira iniciada em zero.
- `GET /api/customers` e `GET /api/customers/{id}`: consulta os clientes e o saldo atual da carteira.
- `POST /api/customers/{id}/wallet/deposits`: adiciona saldo ficticio. Exemplo: `{"amount": 100.00}`. A recarga fica registrada com data, valor e saldo apos a operacao.
- `GET /api/customers/{id}/wallet/deposits`: consulta o historico das recargas simuladas.
- `POST /api/customers/{id}/cards`: registra um cartao ficticio; `GET /api/customers/{id}/cards` lista os cartoes cadastrados.

PIX e debito usam o mesmo saldo da carteira. Cartoes de credito possuem um limite de teste separado. Para evitar armazenar dados sensiveis, o cadastro de cartao aceita apenas bandeira, tipo, validade e os quatro ultimos digitos ficticios; nao recebe nem salva numero completo ou CVV. A recarga nao movimenta dinheiro real e deve ser usada apenas em ambiente de desenvolvimento/simulacao.

## Reservas e agendamentos

- `POST /api/reservations`: cria uma reserva pendente informando cliente, evento, tipo de ingresso, quantidade e data/hora futura.
- `GET /api/customers/{id}/reservations` e `GET /api/customers/{id}/reservations/{reservationId}`: consulta reservas do cliente.
- `POST /api/customers/{id}/reservations/{reservationId}/cancel`: cancela uma reserva pendente.

Reservas pendentes seguram as vagas por 10 minutos. Se nao forem pagas nesse prazo, o sistema as cancela automaticamente; tambem e possivel cancelar uma reserva manualmente. Os dois casos liberam as vagas. A criacao valida status do evento, preco do ingresso, capacidade e conflitos de horario entre servicos do mesmo organizador.

## Pagamentos simulados

- `POST /api/customers/{customerId}/reservations/{reservationId}/payments`: inicia um pagamento para uma reserva pendente usando `PIX`, `DEBITO` ou `CREDITO`. A resposta começa com status `PENDENTE`.
- `POST /api/customers/{customerId}/reservations/{reservationId}/payments/simulate`: no modo de estudo habilitado, valida e cria o pagamento e simula imediatamente um webhook aprovado. Retorna o pagamento como `APROVADO`; falhas de validacao retornam o erro correspondente e nao criam pagamento.
- Exemplo de chamada do simulador para PIX: `POST /api/customers/1/reservations/1/payments/simulate` com o corpo `{"method":"PIX"}`. Para credito, envie tambem `cardId` e, opcionalmente, `installments`.
- PIX nao tem taxa e debito acrescenta 2% ao valor da reserva; ambos descontam o total da carteira do cliente.
- Credito exige `cardId`, desconta do limite disponivel e permite ate 12 parcelas. Uma parcela nao tem juros; cada parcela adicional acrescenta 1,5% do valor original ao total.
- O saldo da carteira ou limite do cartao fica reservado ao iniciar a simulacao. Uma recusa ou expiracao devolve o valor; o sistema nao recebe numero completo nem CVV do cartao.
- Cada reserva aceita um pagamento. A reserva so fica `CONFIRMADO` quando chega a aprovacao do webhook; uma recusa cancela a reserva e libera a vaga.
- `POST /api/payments/webhook`: recebe `paymentId`, um `eventId` unico do provedor e `outcome` (`APROVADO` ou `RECUSADO`); exige o cabecalho secreto `X-Webhook-Secret`. Repetir a mesma notificacao nao repete as alteracoes.
- O webhook continua disponivel para testar aprovacoes e recusas manualmente. O endpoint `/payments/simulate` e uma conveniencia para o frontend durante o estudo, nao integra um provedor real e deve permanecer desativado fora desse ambiente.
- Essa chave compartilhada e uma protecao inicial para o estudo, nao substitui a verificacao de assinatura oficial de um provedor real.
- Depois que uma aprovacao e gravada, o EventPay envia ao cliente um e-mail com evento, horario, ingresso, valor, taxas, codigo `EVP-{id da reserva}` e link para consultar a reserva. Uma falha no envio e registrada no log e nao desfaz o pagamento confirmado.

### Configurar e-mail

O envio usa SMTP e, por padrao, espera um servidor em `localhost:1025`. Para receber os e-mails localmente sem envia-los a clientes, inicie o Mailpit em outro terminal:

```powershell
docker run --rm -d --name eventpay-mailpit -p 127.0.0.1:1025:1025 -p 127.0.0.1:8025:8025 axllent/mailpit
```

Abra `http://localhost:8025` para visualizar as mensagens. Para outro servidor SMTP, defina `MAIL_HOST` e `MAIL_PORT`. Se ele exigir autenticacao, configure tambem `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH=true` e, quando aplicavel, `MAIL_SMTP_STARTTLS=true`. Informe `MAIL_FROM` para definir o remetente e `EVENTPAY_PUBLIC_BASE_URL` para definir o endereco base usado no link da reserva.

Esses valores podem ser definidos como variaveis de ambiente; nao coloque senhas ou credenciais de e-mail no codigo. Os testes automatizados usam um servidor SMTP ficticio local e nao enviam mensagens reais.

Exemplo de pagamento no credito:

```json
{
  "method": "CREDITO",
  "cardId": 1,
  "installments": 3
}
```

Exemplo de notificacao de aprovacao:

```json
{
  "paymentId": 1,
  "eventId": "evento-teste-001",
  "outcome": "APROVADO"
}
```

Para parar o banco:

```powershell
docker compose down
```

O volume `eventpay-postgres-data` preserva os dados entre reinicializacoes. Para apagar os dados locais, use `docker compose down -v`.
