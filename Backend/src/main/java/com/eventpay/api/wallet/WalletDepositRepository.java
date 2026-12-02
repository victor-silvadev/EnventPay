package com.eventpay.api.wallet;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WalletDepositRepository extends JpaRepository<WalletDeposit, Long> {

	List<WalletDeposit> findAllByWalletCustomerIdOrderByIdAsc(Long customerId);

	Optional<WalletDeposit> findByIdAndWalletCustomerId(Long id, Long customerId);
}
