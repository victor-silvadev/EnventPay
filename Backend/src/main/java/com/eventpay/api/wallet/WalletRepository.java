package com.eventpay.api.wallet;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

	Optional<Wallet> findByCustomerId(Long customerId);

	boolean existsByCustomerId(Long customerId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select wallet from Wallet wallet where wallet.customer.id = :customerId")
	Optional<Wallet> findByCustomerIdForUpdate(@Param("customerId") Long customerId);

	@Modifying
	@Query("""
			update Wallet wallet
			set wallet.balance = wallet.balance - :amount
			where wallet.customer.id = :customerId
			  and wallet.balance >= :amount
			""")
	int debitBalanceIfSufficient(
			@Param("customerId") Long customerId,
			@Param("amount") BigDecimal amount);

	@Modifying
	@Query("""
			update Wallet wallet
			set wallet.balance = wallet.balance + :amount
			where wallet.customer.id = :customerId
			""")
	int addBalance(
			@Param("customerId") Long customerId,
			@Param("amount") BigDecimal amount);
}
