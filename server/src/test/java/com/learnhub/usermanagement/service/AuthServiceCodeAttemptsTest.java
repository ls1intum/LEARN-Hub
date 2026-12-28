package com.learnhub.usermanagement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learnhub.usermanagement.dto.request.VerifyCodeRequest;
import com.learnhub.usermanagement.entity.User;
import com.learnhub.usermanagement.entity.enums.UserRole;
import com.learnhub.usermanagement.repository.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Runs against a real table, because the attempt limit is enforced by the
 * database update. Only this table is created: H2 cannot generate the
 * Postgres-only column types of the other entities.
 */
@SpringBootTest
@TestPropertySource(properties = {"spring.datasource.url=jdbc:h2:mem:codeattempts;DB_CLOSE_DELAY=-1",
		"spring.datasource.driver-class-name=org.h2.Driver", "spring.jpa.hibernate.ddl-auto=none",
		"spring.flyway.enabled=false", "app.db-seed.enabled=false", "spring.ai.openai.api-key=test-key"})
class AuthServiceCodeAttemptsTest {

	@Autowired
	private AuthService authService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private EmailService emailService;

	private User teacher;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("DROP TABLE IF EXISTS verification_codes");
		jdbcTemplate.execute("""
				CREATE TABLE verification_codes (
				    id UUID PRIMARY KEY,
				    user_id UUID NOT NULL,
				    code VARCHAR(6) NOT NULL,
				    expires_at TIMESTAMP NOT NULL,
				    attempts INTEGER NOT NULL,
				    used VARCHAR(1) NOT NULL,
				    created_at TIMESTAMP NOT NULL
				)""");

		teacher = new User();
		teacher.setId(UUID.randomUUID());
		teacher.setEmail("teacher@example.com");
		teacher.setFirstName("Ada");
		teacher.setRole(UserRole.TEACHER);
		when(userRepository.findByEmail(teacher.getEmail())).thenReturn(Optional.of(teacher));
	}

	@Test
	void rightCodeIsRejectedAfterThreeWrongCodes() {
		String code = requestCode();
		enterWrongCodeThreeTimes(code);

		assertRejected(code);
	}

	@Test
	void newCodeWorksAfterBlockedCode() {
		enterWrongCodeThreeTimes(requestCode());
		jdbcTemplate.update("UPDATE verification_codes SET created_at = created_at - INTERVAL '30' SECOND");

		String newCode = requestCode();

		assertThat(authService.verifyCode(verifyRequest(newCode))).isEqualTo(teacher);
	}

	@Test
	void secondCodeRequestWithinWaitIsRejected() {
		String code = requestCode();

		assertThatThrownBy(() -> authService.requestVerificationCode(teacher.getEmail()))
				.hasMessage("Please wait 30 seconds before requesting a new code");

		verify(emailService, times(1)).sendVerificationCode(any(), any(), any());
		assertThat(authService.verifyCode(verifyRequest(code))).isEqualTo(teacher);
	}

	private String requestCode() {
		authService.requestVerificationCode(teacher.getEmail());
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emailService, atLeastOnce()).sendVerificationCode(eq(teacher.getEmail()), code.capture(), any());
		return code.getValue();
	}

	private void enterWrongCodeThreeTimes(String rightCode) {
		String wrongCode = rightCode.equals("000000") ? "000001" : "000000";
		for (int i = 0; i < 3; i++) {
			assertRejected(wrongCode);
		}
	}

	private void assertRejected(String code) {
		assertThatThrownBy(() -> authService.verifyCode(verifyRequest(code)))
				.hasMessage("Invalid or expired verification code");
	}

	private VerifyCodeRequest verifyRequest(String code) {
		VerifyCodeRequest request = new VerifyCodeRequest();
		request.setEmail(teacher.getEmail());
		request.setCode(code);
		return request;
	}
}
