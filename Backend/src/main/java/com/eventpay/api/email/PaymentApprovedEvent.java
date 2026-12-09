package com.eventpay.api.email;

import com.eventpay.api.payment.PaymentMethod;
import com.eventpay.api.reservation.TicketType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PaymentApprovedEvent(
		String customerName,
		String customerEmail,
		Long customerId,
		Long reservationId,
		String eventName,
		TicketType ticketType,
		int quantity,
		OffsetDateTime scheduledAt,
		PaymentMethod paymentMethod,
		int installments,
		BigDecimal principalAmount,
		BigDecimal feeAmount,
		BigDecimal totalAmount) {
}
