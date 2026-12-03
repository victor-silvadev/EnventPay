package com.eventpay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class EventPayBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(EventPayBackendApplication.class, args);
	}

}
