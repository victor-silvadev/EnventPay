package com.eventpay.api.customer;

import com.eventpay.shared.error.ResourceConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "payment_cards")
public class PaymentCard {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_id", nullable = false)
	private Customer customer;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private CardType type;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private CardBrand brand;

	@Column(name = "last_four", nullable = false, length = 4)
	private String lastFour;

	@Column(name = "expiration_month", nullable = false)
	private int expirationMonth;

	@Column(name = "expiration_year", nullable = false)
	private int expirationYear;

	@Column(name = "credit_limit", precision = 12, scale = 2)
	private BigDecimal creditLimit;

	@Column(name = "available_limit", precision = 12, scale = 2)
	private BigDecimal availableLimit;

	protected PaymentCard() {
	}

	public PaymentCard(
			Customer customer,
			CardType type,
			CardBrand brand,
			String lastFour,
			int expirationMonth,
			int expirationYear,
			BigDecimal creditLimit) {
		this.customer = customer;
		this.type = type;
		this.brand = brand;
		this.lastFour = lastFour;
		this.expirationMonth = expirationMonth;
		this.expirationYear = expirationYear;
		this.creditLimit = creditLimit;
		this.availableLimit = creditLimit;
	}

	public Long getId() {
		return id;
	}

	public CardType getType() {
		return type;
	}

	public CardBrand getBrand() {
		return brand;
	}

	public String getLastFour() {
		return lastFour;
	}

	public int getExpirationMonth() {
		return expirationMonth;
	}

	public int getExpirationYear() {
		return expirationYear;
	}

	public BigDecimal getCreditLimit() {
		return creditLimit;
	}

	public BigDecimal getAvailableLimit() {
		return availableLimit;
	}

	public void useCredit(BigDecimal amount) {
		if (availableLimit.compareTo(amount) < 0) {
			throw new ResourceConflictException("O limite disponivel do cartao e insuficiente.");
		}
		availableLimit = availableLimit.subtract(amount);
	}

	public void refundCredit(BigDecimal amount) {
		availableLimit = availableLimit.add(amount);
		if (availableLimit.compareTo(creditLimit) > 0) {
			throw new IllegalStateException("O estorno ultrapassaria o limite original do cartao.");
		}
	}
}
