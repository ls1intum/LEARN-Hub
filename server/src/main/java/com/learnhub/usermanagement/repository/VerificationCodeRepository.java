package com.learnhub.usermanagement.repository;

import com.learnhub.usermanagement.entity.VerificationCode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface VerificationCodeRepository extends JpaRepository<VerificationCode, UUID> {

	Optional<VerificationCode> findByUserIdAndCodeAndUsedAndExpiresAtAfter(UUID userId, String code, String used,
			LocalDateTime currentTime);

	List<VerificationCode> findByUserId(UUID userId);

	boolean existsByUserIdAndCreatedAtAfter(UUID userId, LocalDateTime time);

	/**
	 * Counts and increases login attempt
	 *
	 * @return 0 if the user has no active code with attempts left
	 */
	@Modifying
	@Transactional
	@Query("""
			update VerificationCode v set v.attempts = v.attempts + 1
			where v.userId = :userId and v.used = 'N'
			and v.expiresAt > :now and v.attempts < :maxAttempts""")
	int claimAttempt(UUID userId, LocalDateTime now, int maxAttempts);
}
