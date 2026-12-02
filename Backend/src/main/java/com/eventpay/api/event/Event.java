package com.eventpay.api.event;

import com.eventpay.api.organizer.Organizer;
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
@Table(name = "events")
public class Event {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "organizer_id", nullable = false)
	private Organizer organizer;

	@Column(nullable = false, length = 150)
	private String name;

	@Column(nullable = false, length = 2000)
	private String description;

	@Column(name = "duration_minutes")
	private Integer durationMinutes;

	private Integer capacity;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private EventStatus status;

	@Column(name = "base_price", nullable = false, precision = 12, scale = 2)
	private BigDecimal basePrice;

	@Column(name = "promotional_price", precision = 12, scale = 2)
	private BigDecimal promotionalPrice;

	@Column(name = "vip_price", precision = 12, scale = 2)
	private BigDecimal vipPrice;

	protected Event() {
	}

	public Event(
			Organizer organizer,
			String name,
			String description,
			Integer durationMinutes,
			Integer capacity,
			EventStatus status,
			BigDecimal basePrice,
			BigDecimal promotionalPrice,
			BigDecimal vipPrice) {
		this.organizer = organizer;
		this.name = name;
		this.description = description;
		this.durationMinutes = durationMinutes;
		this.capacity = capacity;
		this.status = status;
		this.basePrice = basePrice;
		this.promotionalPrice = promotionalPrice;
		this.vipPrice = vipPrice;
	}

	public Long getId() {
		return id;
	}

	public Organizer getOrganizer() {
		return organizer;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public Integer getDurationMinutes() {
		return durationMinutes;
	}

	public Integer getCapacity() {
		return capacity;
	}

	public EventStatus getStatus() {
		return status;
	}

	public BigDecimal getBasePrice() {
		return basePrice;
	}

	public BigDecimal getPromotionalPrice() {
		return promotionalPrice;
	}

	public BigDecimal getVipPrice() {
		return vipPrice;
	}
}
