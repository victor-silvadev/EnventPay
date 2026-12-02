package com.eventpay.shared.error;

public class InvalidBusinessRequestException extends RuntimeException {

	public InvalidBusinessRequestException(String message) {
		super(message);
	}
}
