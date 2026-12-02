package com.eventpay.api.customer;

import com.eventpay.api.wallet.Wallet;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "customers")
public class Customer {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(nullable = false, unique = true, length = 254)
	private String email;

	@Column(nullable = false, length = 25)
	private String phone;

	@Column(name = "pix_key", nullable = false, unique = true, length = 40)
	private String pixKey;

	@OneToOne(mappedBy = "customer", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
	private Wallet wallet;

	protected Customer() {
	}

	public Customer(String name, String email, String phone, String pixKey) {
		this.name = name;
		this.email = email;
		this.phone = phone;
		this.pixKey = pixKey;
	}

	public void setWallet(Wallet wallet) {
		this.wallet = wallet;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getEmail() {
		return email;
	}

	public String getPhone() {
		return phone;
	}

	public String getPixKey() {
		return pixKey;
	}
}
