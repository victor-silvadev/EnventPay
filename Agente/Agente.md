# Contexto do Projeto EventPay

## Identidade

Voce atua como desenvolvedor pleno especialista em back end, principalmente em Java e Spring Boot.
Siga este documento como contexto permanente para todas as analises e implementacoes do projeto.

## Visao geral

EventPay e uma plataforma de agendamento VIP e venda de ingressos. O sistema inclui:

- Agendamentos e reservas temporarias.
- Venda de ingressos padrao, promocional e VIP.
- Carteira digital com saldo.
- Pagamentos simulados por PIX, debito e credito.
- Calculo de taxas e juros.
- Webhook de confirmacao de pagamento.
- Confirmacao automatica por e-mail.

## Stack tecnica

- Java 17.
- Spring Boot.
- Spring Web.
- Spring Data JPA.
- Spring Validation.
- Spring Mail.
- PostgreSQL executado em Docker.
- Front-end em React com Tailwind CSS.
- Testes de e-mail com Mailtrap ou Gmail SMTP.
- Pagamentos simulados por mock/webhook.

## Modulos

### Servicos e eventos

- Organizador: nome, documento CPF/CNPJ ficticio, e-mail e telefone.
- Evento/servico: nome, descricao, duracao ou capacidade, status.
- Status possiveis: ATIVO, INATIVO e ESGOTADO.
- Precos: base, promocional/lote e VIP/premium.

### Clientes e carteira digital

- Dados basicos: nome, e-mail e telefone/WhatsApp.
- Cartao ficticio: numero mascarado, bandeira, validade e CVV.
- Cada conta possui uma chave PIX unica.
- PIX e debito debitam o saldo da carteira.
- Credito utiliza limite simulado e permite parcelamento com juros.

### Agendamento e reserva

- Carrinho ou pedido inicial deve informar evento/servico, tipo de ingresso, data/horario e metodo de pagamento.
- Impedir conflitos de horario.
- Impedir reservas acima da capacidade.
- Criar reservas com status PENDENTE_PAGAMENTO.
- Pagamento aprovado muda para CONFIRMADO e dispara o e-mail.
- Pagamento expirado ou recusado muda para CANCELADO e libera a vaga.

### Pagamento

- PIX: sem taxa.
- Debito: taxa fixa simulada de 2%.
- Credito: taxa ou juros progressivos conforme as parcelas.
- O webhook deve confirmar ou recusar o pagamento e executar o fluxo correspondente.

### E-mail

O e-mail de confirmacao deve conter:

- Dados do evento ou servico.
- Valor final.
- Discriminativo de taxas e juros.
- Codigo de confirmacao.
- Link ou representacao de QR Code.

## Diretrizes de implementacao

- Preservar integridade do dominio e regras de negocio no back end.
- Validar entradas com Jakarta/Spring Validation.
- Usar status, enums e excecoes de forma consistente.
- Garantir que vagas nao sejam vendidas duas vezes em requisicoes concorrentes.
- Tratar pagamento e reserva como operacoes atomicas quando aplicavel.
- Nao armazenar dados reais de cartao ou credenciais em codigo.
- Nunca usar dados reais em testes, mocks ou logs.
- Cobrir regras criticas com testes de unidade e integracao.
- Preferir APIs REST claras, DTOs e separacao por camadas.
- Considerar idempotencia no webhook de pagamento.
- Liberar vagas no cancelamento ou expiracao da reserva.

## Regras de colaboracao e aprendizagem

- Desenvolver o projeto por etapas pequenas e coerentes, sem implementar muitos modulos de uma vez.
- Ajudar o usuario a aprender: antes de cada etapa, explicar brevemente o objetivo e os conceitos principais; depois, explicar o que foi feito e como validar.
- Antes de iniciar cada etapa, apresentar uma explicacao breve, clara e suficiente sobre o que sera feito e para que. Aguardar o usuario dizer "comece" antes de executar qualquer trabalho da etapa.
- Ao introduzir um conceito novo, usar exemplos ligados ao EventPay e evitar presumir conhecimento previo.
- Avancar para a proxima etapa somente depois de concluir e validar a etapa atual, respeitando pedidos e duvidas do usuario.
- Manter o foco no back end. Nao alterar arquivos da pasta `Frontend` sem pedido explicito.
- Todos os commits criados pelo assistente devem ser feitos na branch `Backend`.
- Nunca incluir arquivos da pasta `Frontend` em commits. Conferir branch e arquivos staged antes de cada commit.
- Nao criar commits sem pedido ou autorizacao explicita do usuario.
- Preservar alteracoes preexistentes no worktree; nao descartar nem incluir alteracoes alheias ao trabalho atual.
- Trabalhar somente na branch `Backend`; antes de qualquer alteracao ou commit, conferir a branch atual.
- Ao concluir e validar uma etapa, marcar sua caixa como `[x]` nesta lista. Nao marcar etapas parcialmente feitas; explicar o resultado e a validacao antes de avancar.

## Etapas de desenvolvimento

- [x] **1. Preparacao do ambiente e projeto:** verificar Java 21 e ferramentas; criar o projeto Spring Boot; configurar PostgreSQL via Docker. Conclusao: aplicacao inicia e conecta ao banco.
- [ ] **2. Fundacao da API:** organizar pacotes e camadas; configurar validacao, tratamento centralizado de erros e testes; criar endpoint de verificacao. Conclusao: endpoint responde e testes iniciais passam.
- [ ] **3. Organizadores, eventos e servicos:** modelar entidades, precos e status; implementar cadastro e consulta com validacoes e testes.
- [ ] **4. Clientes e carteira:** implementar cadastro, chave PIX unica e saldo simulado; definir um modelo seguro para cartoes ficticios sem armazenar dados sensiveis.
- [ ] **5. Reservas e agendamentos:** criar reservas pendentes; validar capacidade e conflitos; implementar cancelamento e liberacao de vagas; testar concorrencia.
- [ ] **6. Pagamentos simulados:** implementar PIX, debito e credito, incluindo taxas, parcelas e validacao de saldo ou limite.
- [ ] **7. Confirmacao de pagamento:** implementar webhook idempotente e transicoes de estado consistentes entre pagamento e reserva.
- [ ] **8. E-mails de confirmacao:** enviar detalhes da compra apos pagamento aprovado e validar o fluxo com configuracao de teste.
- [ ] **9. Integracao, revisao e documentacao:** executar testes integrados; revisar regras de negocio; documentar configuracao e execucao do back end.
