package com.eventpay.api.wallet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/customers/{customerId}/wallet")
public class WalletController {

	private final WalletService walletService;

	public WalletController(WalletService walletService) {
		this.walletService = walletService;
	}

	@PostMapping("/deposits")
	public ResponseEntity<DepositResponse> deposit(
			@PathVariable Long customerId,
			@Valid @RequestBody DepositRequest request) {
		WalletDeposit deposit = walletService.deposit(customerId, request.amount());
		return ResponseEntity.created(URI.create(
						"/api/customers/" + customerId + "/wallet/deposits/" + deposit.getId()))
				.body(DepositResponse.from(deposit));
	}

	@GetMapping("/deposits")
	public List<DepositResponse> getDeposits(@PathVariable Long customerId) {
		return walletService.getDeposits(customerId).stream()
				.map(DepositResponse::from)
				.toList();
	}

	@GetMapping("/deposits/{depositId}")
	public DepositResponse getDeposit(@PathVariable Long customerId, @PathVariable Long depositId) {
		return DepositResponse.from(walletService.getDeposit(customerId, depositId));
	}

	public record DepositRequest(
			@NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount) {
	}

	public record DepositResponse(Long id, BigDecimal amount, BigDecimal balanceAfter, OffsetDateTime createdAt) {

		private static DepositResponse from(WalletDeposit deposit) {
			return new DepositResponse(
					deposit.getId(),
					deposit.getAmount(),
					deposit.getBalanceAfter(),
					deposit.getCreatedAt());
		}
	}
}
