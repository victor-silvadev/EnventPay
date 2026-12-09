package com.eventpay.api.wallet;

import com.eventpay.api.customer.Customer;
import com.eventpay.shared.error.ResourceConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "wallets")
public class Wallet {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_id", nullable = false, unique = true)
	private Customer customer;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal balance;

	protected Wallet() {
	}

	public Wallet(Customer customer, BigDecimal balance) {
		this.customer = customer;
		this.balance = balance;
	}

	public void addToBalance(BigDecimal amount) {
		balance = balance.add(amount);
	}

	public void subtractFromBalance(BigDecimal amount) {
		if (balance.compareTo(amount) < 0) {
			throw new ResourceConflictException("O saldo da carteira e insuficiente.");
		}
		balance = balance.subtract(amount);
	}

	public void refund(BigDecimal amount) {
		balance = balance.add(amount);
	}

	public Long getId() {
		return id;
	}

	public BigDecimal getBalance() {
		return balance;
	}
}
