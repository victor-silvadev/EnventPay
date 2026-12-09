package com.eventpay.api.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Component
public class PaymentConfirmationEmailListener {

	private static final Logger logger = LoggerFactory.getLogger(PaymentConfirmationEmailListener.class);
	private static final DateTimeFormatter DATE_FORMAT =
			DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm xxx", Locale.forLanguageTag("pt-BR"));

	private final JavaMailSender mailSender;
	private final String senderAddress;
	private final String publicBaseUrl;

	public PaymentConfirmationEmailListener(
			JavaMailSender mailSender,
			@Value("${eventpay.email.from}") String senderAddress,
			@Value("${eventpay.public-base-url}") String publicBaseUrl) {
		this.mailSender = mailSender;
		this.senderAddress = senderAddress;
		this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void sendConfirmation(PaymentApprovedEvent event) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(senderAddress);
		message.setTo(event.customerEmail());
		message.setSubject("Pagamento confirmado - EventPay");
		message.setText(buildMessage(event));

		try {
			mailSender.send(message);
		} catch (MailException exception) {
			logger.error("Nao foi possivel enviar o e-mail da reserva {}.", event.reservationId(), exception);
		}
	}

	private String buildMessage(PaymentApprovedEvent event) {
		String confirmationCode = "EVP-" + event.reservationId();
		String reservationUrl = publicBaseUrl + "/api/customers/" + event.customerId()
				+ "/reservations/" + event.reservationId();
		NumberFormat currencyFormat = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"));

		return """
				Ola, %s!

				Seu pagamento foi aprovado e sua reserva esta confirmada.

				Evento/servico: %s
				Data e horario: %s
				Ingresso: %d x %s
				Pagamento: %s em %d parcela(s)

				Valor da reserva: %s
				Taxas e juros: %s
				Valor total pago: %s

				Codigo de confirmacao: %s
				Link da reserva: %s
				""".formatted(
				event.customerName(),
				event.eventName(),
				DATE_FORMAT.format(event.scheduledAt()),
				event.quantity(),
				event.ticketType(),
				event.paymentMethod(),
				event.installments(),
				currencyFormat.format(event.principalAmount()),
				currencyFormat.format(event.feeAmount()),
				currencyFormat.format(event.totalAmount()),
				confirmationCode,
				reservationUrl);
	}
}
