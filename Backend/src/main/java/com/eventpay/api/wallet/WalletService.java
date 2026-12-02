package com.eventpay.api.wallet;

import com.eventpay.api.customer.CustomerRepository;
import com.eventpay.shared.error.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class WalletService {

	private final CustomerRepository customerRepository;
	private final WalletRepository walletRepository;
	private final WalletDepositRepository walletDepositRepository;

	public WalletService(
			CustomerRepository customerRepository,
			WalletRepository walletRepository,
			WalletDepositRepository walletDepositRepository) {
		this.customerRepository = customerRepository;
		this.walletRepository = walletRepository;
		this.walletDepositRepository = walletDepositRepository;
	}

	@Transactional
	public WalletDeposit deposit(Long customerId, BigDecimal amount) {
		if (!customerRepository.existsById(customerId)) {
			throw new ResourceNotFoundException("Cliente nao encontrado.");
		}
		Wallet wallet = walletRepository.findByCustomerIdForUpdate(customerId)
				.orElseThrow(() -> new IllegalStateException("A carteira do cliente nao foi encontrada."));
		wallet.addToBalance(amount);
		return walletDepositRepository.save(new WalletDeposit(
				wallet,
				amount,
				wallet.getBalance(),
				OffsetDateTime.now(ZoneOffset.UTC)));
	}

	@Transactional(readOnly = true)
	public List<WalletDeposit> getDeposits(Long customerId) {
		if (!customerRepository.existsById(customerId)) {
			throw new ResourceNotFoundException("Cliente nao encontrado.");
		}
		return walletDepositRepository.findAllByWalletCustomerIdOrderByIdAsc(customerId);
	}

	@Transactional(readOnly = true)
	public WalletDeposit getDeposit(Long customerId, Long depositId) {
		return walletDepositRepository.findByIdAndWalletCustomerId(depositId, customerId)
				.orElseThrow(() -> new ResourceNotFoundException("Recarga nao encontrada."));
	}
}
