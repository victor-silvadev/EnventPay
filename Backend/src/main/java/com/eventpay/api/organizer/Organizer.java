package com.eventpay.api.organizer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "organizers")
public class Organizer {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 120)
	private String name;

	@Column(nullable = false, unique = true, length = 14)
	private String document;

	@Column(nullable = false, length = 254)
	private String email;

	@Column(nullable = false, length = 25)
	private String phone;

	protected Organizer() {
	}

	public Organizer(String name, String document, String email, String phone) {
		this.name = name;
		this.document = document;
		this.email = email;
		this.phone = phone;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getDocument() {
		return document;
	}

	public String getEmail() {
		return email;
	}

	public String getPhone() {
		return phone;
	}
}
