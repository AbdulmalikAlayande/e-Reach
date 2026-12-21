package ng.ereach.facilityserver.iam;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import ng.ereach.facilityserver.PostgresIntegrationTest;
import ng.ereach.facilityserver.iam.services.AuthenticatorSecretGenerator;
import ng.ereach.facilityserver.iam.services.AuthenticatorSecretGenerator.Algorithm;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.SystemActors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ER-007, part 2: MFA at sign-in (item 4) and the password plus MFA way past a backoff (item 6), through the
 * endpoints of D-036, against the real application and PostgreSQL. The account is Amina Bello, the first platform
 * operator, made through the setup endpoint because that is the only way an account exists yet. Time starts at
 * 01/11/2026 09:00 UTC and stands still unless a case moves it, so authenticator codes and the backoff are exact; a code can be used at the step before,
 * at and after that moment, and each step only once.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SignInMfaTests extends PostgresIntegrationTest {

	static final Instant NOW = Instant.parse("2026-11-01T09:00:00Z");
	static final long NOW_STEP = NOW.getEpochSecond() / 30;

	static final String USERNAME = "amina.bello";
	static final String PASSWORD = "Ikeja-General-26";

	private static final String SIGN_IN = "/api/v1/auth/sign-in";
	private static final String SIGN_IN_WITH_MFA = "/api/v1/auth/sign-in/mfa";
	private static final String MFA = "/api/v1/auth/mfa";
	private static final String MFA_SETUP = "/api/v1/auth/mfa/setup";
	private static final String MFA_CONFIRM = "/api/v1/auth/mfa/confirm";
	private static final String SIGN_OUT = "/api/v1/auth/sign-out";
	private static final String SESSION = "/api/v1/auth/session";

	private static final String RIGHT_PASSWORD = "{\"username\": \"amina.bello\", \"password\": \"Ikeja-General-26\"}";
	private static final String WRONG_PASSWORD = "{\"username\": \"amina.bello\", \"password\": \"wrong-password\"}";

	@TestConfiguration
	static class TestClock {
		@Bean
		@Primary
		MovableClock movableTestClock() {
			return new MovableClock(NOW);
		}
	}

	@Value("${spring.datasource.url}")
	String databaseUrl;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	MovableClock clock;

	@MockitoSpyBean
	PasswordEncoder passwordEncoder;

	@BeforeEach
	void startWithTheOperatorCreated() throws Exception {
		clock.moveTo(NOW);
		JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(databaseUrl, "ereach_owner", "ereach_owner"));
		owner.execute("TRUNCATE audit_event, idempotency_record, invitation, sign_in_throttle, mfa_challenge, mfa_method, practitioner_profile, role_assignment, "
				+ "facility_membership, user_security_key, facility_setting, clinic, facility, lga, state");
		owner.update("DELETE FROM user_account WHERE kind = 'person'");
		send(post("/api/v1/setup/platform-operator"), """
				{"fullName": "Amina Bello", "username": "amina.bello", "email": "amina.bello@primexhospital.ng",
				 "password": "Ikeja-General-26", "pin": "4821"}
				""", null).andExpect(status().isCreated());
	}

	// ------------------------------------------------------------------ requests

	/** Sends JSON with a CSRF token and an Idempotency-Key, in the given session if there is one. */
	private ResultActions send(MockHttpServletRequestBuilder request, String json, Cookie session) throws Exception {
		request.contentType(MediaType.APPLICATION_JSON).content(json)
				.header("Idempotency-Key", Ids.newId().toString()).with(csrf());
		if (session != null) {
			request.cookie(session);
		}
		return mockMvc.perform(request);
	}

	private static Cookie sessionOf(ResultActions result) {
		Cookie session = result.andReturn().getResponse().getCookie("SESSION");
		assertNotNull(session, "No session cookie was set");
		return session;
	}

	private static String codeFor(String manualEntryKey, long step) {
		return AuthenticatorSecretGenerator.generateCode(
				AuthenticatorSecretGenerator.decodeBase32(manualEntryKey), step, Algorithm.SHA1, 6);
	}

	private long currentStep() {
		return clock.instant().getEpochSecond() / 30;
	}

	/** A six-digit code that no step in the drift window produces. */
	private String wrongCodeFor(String manualEntryKey) {
		long step = currentStep();
		List<String> window = List.of(codeFor(manualEntryKey, step - 1), codeFor(manualEntryKey, step),
				codeFor(manualEntryKey, step + 1));
		String wrong = "000000";
		for (int candidate = 1; window.contains(wrong); candidate++) {
			wrong = String.format("%06d", candidate);
		}
		return wrong;
	}

	private static String code(String code) {
		return "{\"method\": \"totp\", \"code\": \"" + code + "\"}";
	}

	private static String passwordAndCode(String password, String code) {
		return "{\"username\": \"amina.bello\", \"password\": \"" + password + "\", \"method\": \"totp\", \"code\": \"" + code + "\"}";
	}

	/** Signs in with the password, sets up the authenticator and confirms it with the given step's code. */
	private String confirmAuthenticatorAtStep(long step) throws Exception {
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));
		ResultActions setup = send(post(MFA_SETUP), "{\"method\": \"totp\"}", session).andExpect(status().isOk());
		String key = JsonPath.read(setup.andReturn().getResponse().getContentAsString(), "$.manualEntryKey");
		send(post(MFA_CONFIRM), code(codeFor(key, step)), session).andExpect(status().isOk());
		return key;
	}

	private Map<String, Object> throttle() {
		return jdbcTemplate.queryForMap("""
				SELECT failed_count, blocked_until, mfa_failed_count, mfa_blocked_until
				FROM sign_in_throttle WHERE username = ?
				""", USERNAME);
	}

	private long throttleRows() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sign_in_throttle", Long.class);
	}

	private static long secondsAfterNow(Object timestamp) {
		return ((Timestamp) timestamp).toInstant().getEpochSecond() - NOW.getEpochSecond();
	}

	/** Runs the same request ten times at once and answers each HTTP status. */
	private static List<Integer> tenAtOnce(Callable<Integer> request) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
			List<Future<Integer>> answers = new ArrayList<>();
			for (int i = 0; i < 10; i++) {
				answers.add(pool.submit(() -> {
					start.await();
					return request.call();
				}));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> answer : answers) {
				statuses.add(answer.get());
			}
			return statuses;
		}
	}

	/** Signs in with the password and then the given step's code; each step works once. */
	private Cookie signedInSession(String key, long step) throws Exception {
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));
		return sessionOf(send(post(MFA), code(codeFor(key, step)), session).andExpect(status().isOk()));
	}

	/** The session's row is deleted, and its cookie no longer works. */
	private void assertSignedOut(Cookie session) throws Exception {
		String sessionId = new String(Base64.getDecoder().decode(session.getValue()));
		assertEquals(0, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM spring_session WHERE session_id = ?", Integer.class, sessionId));
		mockMvc.perform(get(SESSION).cookie(session))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
	}

	private Instant endOfDelay(String column) {
		return ((Timestamp) throttle().get(column)).toInstant();
	}

	/** Sends this many wrong codes with the password, waiting each delay out, and stops at the last one's moment. */
	private void failPasswordAndCodeTimes(String key, int failures) throws Exception {
		for (int failure = 1; failure <= failures; failure++) {
			if (failure > 1) {
				clock.moveTo(endOfDelay("mfa_blocked_until"));
			}
			send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, wrongCodeFor(key)), null)
					.andExpect(status().isUnauthorized());
		}
	}

	/** A session at the code step after four wrong codes, with the clock at the end of the fourth delay. */
	private Cookie sessionAfterFourWrongCodes(String key) throws Exception {
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));
		for (int failure = 1; failure <= 4; failure++) {
			send(post(MFA), code(wrongCodeFor(key)), session).andExpect(status().isUnauthorized());
			clock.moveTo(endOfDelay("blocked_until"));
		}
		assertEquals(4, throttle().get("failed_count"));
		return session;
	}

	// ------------------------------------------------------------------ item 4: the code after the password

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-76 | The CSRF token is issued to a client with no session")
	void csrfTokenIsIssued() throws Exception {
		// Given a client that has never called the server.

		// When it asks for the CSRF token.
		mockMvc.perform(get("/api/v1/auth/csrf"))
				// Then the token is set as a cookie the client can read, and the answer is not cached.
				.andExpect(status().isNoContent())
				.andExpect(cookie().exists("XSRF-TOKEN"))
				.andExpect(cookie().httpOnly("XSRF-TOKEN", false));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, item 4, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-77 | With a confirmed authenticator, the password leads only to the code step")
	void passwordLeadsToTheCodeStep() throws Exception {
		// Given an account with a confirmed authenticator, and an earlier session from this client.
		confirmAuthenticatorAtStep(NOW_STEP - 1);
		Cookie earlier = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));

		// When the right password is sent in that session.
		ResultActions signIn = send(post(SIGN_IN), RIGHT_PASSWORD, earlier)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("MFA_CODE"))
				.andExpect(jsonPath("$.methods[0]").value("totp"));

		// Then the session ID is new, the session is at the code step, and it cannot reach MFA setup.
		Cookie session = sessionOf(signIn);
		assertNotEquals(earlier.getValue(), session.getValue());
		send(get(SESSION), "", session).andExpect(jsonPath("$.stage").value("MFA_CODE"));
		send(post(MFA_SETUP), "{\"method\": \"totp\"}", session)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, item 4, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-78 | The right code finishes sign-in with a new session ID and clears the backoff")
	void rightCodeFinishesSignIn() throws Exception {
		// Given a session at the code step, after one earlier wrong password.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		send(post(SIGN_IN), WRONG_PASSWORD, null).andExpect(status().isUnauthorized());
		jdbcTemplate.update("UPDATE sign_in_throttle SET blocked_until = ?", Timestamp.from(NOW.minusSeconds(1)));
		Cookie atCodeStep = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));

		// When the current code is sent.
		ResultActions verified = send(post(MFA), code(codeFor(key, NOW_STEP)), atCodeStep)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("SIGNED_IN"));

		// Then the session ID is new, the session is signed in, and the backoff row is gone.
		Cookie signedIn = sessionOf(verified);
		assertNotEquals(atCodeStep.getValue(), signedIn.getValue());
		send(get(SESSION), "", signedIn)
				.andExpect(jsonPath("$.stage").value("SIGNED_IN"))
				.andExpect(jsonPath("$.username").value(USERNAME));
		assertEquals(0, throttleRows());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 acceptance criterion (each code works once), D-014, D-036; replaces TC-007-54</p>
	 */
	@Test
	@DisplayName("TC-007-79 | The code that confirmed the authenticator cannot sign in")
	void confirmingCodeCannotBeUsedAgain() throws Exception {
		// Given an authenticator confirmed with the current code, and a session at the code step.
		String key = confirmAuthenticatorAtStep(NOW_STEP);
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));

		// When the same code is sent at the same moment.
		send(post(MFA), code(codeFor(key, NOW_STEP)), session)
				// Then it is refused with the generic answer.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-035, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-80 | A wrong code gets the generic answer and counts in the password backoff")
	void wrongCodeCountsInTheBackoff() throws Exception {
		// Given a session at the code step.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));

		// When a wrong code is sent.
		send(post(MFA), code(wrongCodeFor(key)), session)
				// Then the answer is the generic problem, and the backoff has one failure with a 15-second delay.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
		Map<String, Object> row = throttle();
		assertEquals(1, row.get("failed_count"));
		assertEquals(15, secondsAfterNow(row.get("blocked_until")));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-81 | A code without a right password first needs a sign-in")
	void codeWithoutPasswordNeedsSignIn() throws Exception {
		// Given an account with a confirmed authenticator, and no session.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);

		// When a right code is sent with no session.
		send(post(MFA), code(codeFor(key, NOW_STEP)), null)
				// Then sign-in is required.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 (from the deadline, sign-in cannot finish without MFA), D-028, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-82 | Past the MFA deadline with no method, the password leads only to MFA setup")
	void pastTheDeadlineOnlyMfaSetup() throws Exception {
		// Given the operator, whose MFA deadline is now, with no MFA method.

		// When the right password is sent.
		ResultActions signIn = send(post(SIGN_IN), RIGHT_PASSWORD, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("MFA_SETUP"));

		// Then the session may set up MFA, but not send a code.
		Cookie session = sessionOf(signIn);
		send(get(SESSION), "", session).andExpect(jsonPath("$.stage").value("MFA_SETUP"));
		send(post(MFA), code("123456"), session).andExpect(status().isForbidden());
		send(post(MFA_SETUP), "{\"method\": \"totp\"}", session).andExpect(status().isOk());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-024, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-83 | Confirming MFA at the setup step finishes sign-in with a new session ID")
	void confirmingAtTheSetupStepFinishesSignIn() throws Exception {
		// Given a session at the MFA setup step with a pending authenticator.
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));
		ResultActions setup = send(post(MFA_SETUP), "{\"method\": \"totp\"}", session).andExpect(status().isOk());
		String key = JsonPath.read(setup.andReturn().getResponse().getContentAsString(), "$.manualEntryKey");

		// When the current code confirms it.
		ResultActions confirmed = send(post(MFA_CONFIRM), code(codeFor(key, NOW_STEP)), session)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));

		// Then the session ID is new and the session is signed in.
		Cookie signedIn = sessionOf(confirmed);
		assertNotEquals(session.getValue(), signedIn.getValue());
		send(get(SESSION), "", signedIn).andExpect(jsonPath("$.stage").value("SIGNED_IN"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 (MFA within 30 days for roles that are not elevated), D-028, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-84 | Before the MFA deadline with no method, the password finishes sign-in and shows the deadline")
	void beforeTheDeadlinePasswordIsEnough() throws Exception {
		// Given an account with no MFA method whose deadline is 30 days away.
		Instant deadline = NOW.plus(Duration.ofDays(30));
		jdbcTemplate.execute("SELECT set_config('app.user_id', '" + SystemActors.INSTALLER.uuid() + "', true); "
				+ "UPDATE user_account SET mfa_required_by = '" + deadline + "' WHERE kind = 'person'");

		// When the right password is sent.
		ResultActions signIn = send(post(SIGN_IN), RIGHT_PASSWORD, null)
				// Then sign-in is finished, and the answer carries the deadline as a reminder.
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("SIGNED_IN"))
				.andExpect(jsonPath("$.mfaRequiredBy").value(deadline.toString()));
		send(get(SESSION), "", sessionOf(signIn)).andExpect(jsonPath("$.stage").value("SIGNED_IN"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F1 acceptance criterion 1, D-024, D-031, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-85 | The operator's whole path: create, sign in, set up MFA, confirm; then setup is closed")
	void operatorsWholePath() throws Exception {
		// Given the operator has been created.

		// When they sign in, set up the authenticator and confirm it.
		String key = confirmAuthenticatorAtStep(NOW_STEP);

		// Then their authenticator is confirmed, they sign in with password and code, and setup answers 404.
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null)
				.andExpect(jsonPath("$.next").value("MFA_CODE")));
		send(post(MFA), code(codeFor(key, NOW_STEP + 1)), session).andExpect(status().isOk());
		send(post("/api/v1/setup/platform-operator"), """
				{"fullName": "Chidi Okafor", "username": "chidi.okafor", "email": "chidi.okafor@primexhospital.ng",
				 "password": "Ikeja-General-26", "pin": "4821"}
				""", null).andExpect(status().isNotFound());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-036</p>
	 */
	@Test
	@DisplayName("TC-007-86 | MFA setup and confirmation without a session need a sign-in")
	void mfaSetupNeedsASession() throws Exception {
		// Given the operator has been created, and no session.

		// When MFA setup and confirmation are called.
		// Then each needs a sign-in, and no method is saved.
		send(post(MFA_SETUP), "{\"method\": \"totp\"}", null)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
		send(post(MFA_CONFIRM), code("123456"), null)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
		assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM mfa_method", Long.class));
	}

	// ------------------------------------------------------------------ item 6: password and code together

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 (a way past a backoff on one's own PC), item 6, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-87 | While backed off, the password and the code together finish sign-in")
	void passwordAndCodeGetPastTheBackoff() throws Exception {
		// Given a confirmed authenticator and a password backoff still running.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		send(post(SIGN_IN), WRONG_PASSWORD, null).andExpect(status().isUnauthorized());
		send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isUnauthorized());

		// When the password and the current code are sent together.
		ResultActions signIn = send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, codeFor(key, NOW_STEP)), null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("SIGNED_IN"));

		// Then the session is signed in and the backoff row is gone.
		send(get(SESSION), "", sessionOf(signIn)).andExpect(jsonPath("$.stage").value("SIGNED_IN"));
		assertEquals(0, throttleRows());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 (its own attempt limit), D-036</p>
	 */
	@Test
	@DisplayName("TC-007-88 | A wrong code with the password counts in its own limit, not the password backoff")
	void wrongCodeCountsInItsOwnLimit() throws Exception {
		// Given a confirmed authenticator and one password failure.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		send(post(SIGN_IN), WRONG_PASSWORD, null).andExpect(status().isUnauthorized());

		// When the password is sent with a wrong code.
		send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, wrongCodeFor(key)), null)
				// Then the answer is generic, the MFA limit has one failure with a 15-second delay,
				// and the password count is unchanged.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
		Map<String, Object> row = throttle();
		assertEquals(1, row.get("mfa_failed_count"));
		assertEquals(15, secondsAfterNow(row.get("mfa_blocked_until")));
		assertEquals(1, row.get("failed_count"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-035, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-89 | The password-and-code limit doubles when each delay is waited out, then stays at 240 seconds")
	void passwordAndCodeLimitDoubles() throws Exception {
		// Given a confirmed authenticator.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		long[] expectedDelays = {15, 30, 60, 120, 240, 240};

		for (int failure = 1; failure <= expectedDelays.length; failure++) {
			// When a wrong code is sent with the password at the moment the delay before it ends.
			send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, wrongCodeFor(key)), null)
					.andExpect(status().isUnauthorized());

			// Then the delay doubles up to 240 seconds.
			assertEquals(failure, throttle().get("mfa_failed_count"));
			assertEquals(clock.instant().plusSeconds(expectedDelays[failure - 1]), endOfDelay("mfa_blocked_until"));
			clock.moveTo(endOfDelay("mfa_blocked_until"));
		}

		// And after the sixth delay the right code finishes sign-in, and the account stays active.
		send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, codeFor(key, currentStep())), null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("SIGNED_IN"));
		assertEquals("active", jdbcTemplate.queryForObject(
				"SELECT status FROM user_account WHERE kind = 'person'", String.class));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-025, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-90 | An account with no confirmed MFA method cannot use the password-and-code way")
	void noConfirmedMethodNoWayPast() throws Exception {
		// Given the operator, who has no MFA method.

		// When the right password is sent with a code.
		send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, "123456"), null)
				// Then the answer is the generic problem.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 acceptance criterion (each code works once), D-014, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-91 | A code already used cannot be used again with the password")
	void usedCodeRefusedWithThePassword() throws Exception {
		// Given an authenticator confirmed with the current code.
		String key = confirmAuthenticatorAtStep(NOW_STEP);

		// When the same code is sent with the password.
		send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, codeFor(key, NOW_STEP)), null)
				// Then it is refused with the generic problem.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-045</p>
	 */
	@Test
	@DisplayName("TC-007-96 | The password-and-code count starts over after 15 minutes without a failure")
	void passwordAndCodeCountStartsOver() throws Exception {
		// Given three wrong codes sent with the password, and the clock 15 minutes after the last.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		failPasswordAndCodeTimes(key, 3);
		clock.moveForward(Duration.ofMinutes(15));

		// When a wrong code is sent with the password.
		send(post(SIGN_IN_WITH_MFA), passwordAndCode(PASSWORD, wrongCodeFor(key)), null)
				.andExpect(status().isUnauthorized());

		// Then it counts as the first failure.
		assertEquals(1, throttle().get("mfa_failed_count"));
		assertEquals(clock.instant().plusSeconds(15), endOfDelay("mfa_blocked_until"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-045</p>
	 */
	@Test
	@DisplayName("TC-007-97 | A failure of either kind postpones the reset of both counts")
	void eitherFailurePostponesTheReset() throws Exception {
		// Given three password failures, then one wrong code with the password 10 minutes after the last of them.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		for (int failure = 1; failure <= 3; failure++) {
			if (failure > 1) {
				clock.moveTo(endOfDelay("blocked_until"));
			}
			send(post(SIGN_IN), WRONG_PASSWORD, null).andExpect(status().isUnauthorized());
		}
		clock.moveForward(Duration.ofMinutes(10));
		failPasswordAndCodeTimes(key, 1);

		// When a wrong password is sent 10 minutes after that wrong code.
		clock.moveForward(Duration.ofMinutes(10));
		send(post(SIGN_IN), WRONG_PASSWORD, null).andExpect(status().isUnauthorized());

		// Then it counts as the fourth password failure.
		assertEquals(4, throttle().get("failed_count"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-036, D-045</p>
	 */
	@Test
	@DisplayName("TC-007-98 | The fifth failure at the code step ends the session")
	void fifthFailureEndsTheSession() throws Exception {
		// Given a session at the code step after four wrong codes, with the fourth delay over.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		Cookie session = sessionAfterFourWrongCodes(key);

		// When a fifth wrong code is sent.
		send(post(MFA), code(wrongCodeFor(key)), session)
				// Then the answer is generic, and the session no longer exists.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
		assertEquals(5, throttle().get("failed_count"));
		mockMvc.perform(get(SESSION).cookie(session))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-036, D-045</p>
	 */
	@Test
	@DisplayName("TC-007-99 | Fewer than five failures keep the session at the code step")
	void fourFailuresKeepTheSession() throws Exception {
		// Given a session at the code step after four wrong codes, with the fourth delay over.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		Cookie session = sessionAfterFourWrongCodes(key);

		// When the right code for that time is sent.
		send(post(MFA), code(codeFor(key, currentStep())), session)
				// Then sign-in finishes and the throttle row is gone.
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("SIGNED_IN"));
		assertEquals(0, throttleRows());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-045</p>
	 */
	@Test
	@DisplayName("TC-007-100 | Wrong codes sent together count as one attempt")
	void wrongCodesTogetherCountOnce() throws Exception {
		// Given a session at the code step.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		Cookie session = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(status().isOk()));
		String wrongCode = code(wrongCodeFor(key));

		// When ten wrong codes are sent at the same moment.
		List<Integer> statuses = tenAtOnce(() -> send(post(MFA), wrongCode, session).andReturn().getResponse().getStatus());

		// Then all ten are refused, and one failure is counted.
		assertEquals(Collections.nCopies(10, 401), statuses);
		assertEquals(1, throttle().get("failed_count"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-036, D-045</p>
	 */
	@Test
	@DisplayName("TC-007-101 | Wrong codes with the password sent together count as one attempt")
	void wrongCodesWithThePasswordTogetherCountOnce() throws Exception {
		// Given a confirmed authenticator and no failures.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		String wrong = passwordAndCode(PASSWORD, wrongCodeFor(key));

		// When ten requests with the password and a wrong code are sent at the same moment.
		List<Integer> statuses = tenAtOnce(() -> send(post(SIGN_IN_WITH_MFA), wrong, null).andReturn().getResponse().getStatus());

		// Then all ten are refused, and one failure is counted.
		assertEquals(Collections.nCopies(10, 401), statuses);
		assertEquals(1, throttle().get("mfa_failed_count"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, item 7</p>
	 */
	@Test
	@DisplayName("TC-007-103 | Sign-out ends the session on the server")
	void signOutEndsTheSession() throws Exception {
		// Given a session that has finished sign-in.
		Cookie session = signedInSession(confirmAuthenticatorAtStep(NOW_STEP - 1), NOW_STEP);

		// When it signs out.
		send(post(SIGN_OUT), "", session).andExpect(status().isNoContent());

		// Then the session is gone from the server, not only the cookie.
		assertSignedOut(session);
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, item 7</p>
	 */
	@Test
	@DisplayName("TC-007-104 | Sign-out works before sign-in is finished")
	void signOutWorksAtEveryStage() throws Exception {
		// Given a session at the MFA setup step.
		Cookie atSetup = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(jsonPath("$.next").value("MFA_SETUP")));

		// When it signs out, then the session is gone.
		send(post(SIGN_OUT), "", atSetup).andExpect(status().isNoContent());
		assertSignedOut(atSetup);

		// And the same holds for a session at the code step.
		confirmAuthenticatorAtStep(NOW_STEP - 1);
		Cookie atCode = sessionOf(send(post(SIGN_IN), RIGHT_PASSWORD, null).andExpect(jsonPath("$.next").value("MFA_CODE")));
		send(post(SIGN_OUT), "", atCode).andExpect(status().isNoContent());
		assertSignedOut(atCode);
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, item 7</p>
	 */
	@Test
	@DisplayName("TC-007-105 | Sign-out needs a session")
	void signOutNeedsASession() throws Exception {
		// Given no session.

		// When sign-out is called.
		send(post(SIGN_OUT), "", null)
				// Then a sign-in is needed.
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, item 7</p>
	 */
	@Test
	@DisplayName("TC-007-106 | Signing out on one PC leaves another PC signed in")
	void signOutLeavesOtherSessions() throws Exception {
		// Given the same user signed in on two PCs.
		String key = confirmAuthenticatorAtStep(NOW_STEP - 1);
		Cookie first = signedInSession(key, NOW_STEP);
		Cookie second = signedInSession(key, NOW_STEP + 1);

		// When the first PC signs out.
		send(post(SIGN_OUT), "", first).andExpect(status().isNoContent());

		// Then only its own session ends.
		assertSignedOut(first);
		mockMvc.perform(get(SESSION).cookie(second)).andExpect(status().isOk());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-025</p>
	 */
	@Test
	@DisplayName("TC-007-107 | An unusable account costs the same password check as a real one")
	void unusableAccountsCostTheSameCheck() throws Exception {
		// Given a name nobody has, a system account, and a suspended account.
		jdbcTemplate.execute("SELECT set_config('app.user_id', '" + SystemActors.INSTALLER.uuid() + "', true); "
				+ "UPDATE user_account SET status = 'suspended' WHERE kind = 'person'");

		for (String username : List.of("nobody", "system.installer", USERNAME)) {
			for (String path : List.of(SIGN_IN, SIGN_IN_WITH_MFA)) {
				clearInvocations(passwordEncoder);

				// When each signs in, with the password alone and with a code.
				send(post(path), passwordAndCode(PASSWORD, "123456").replace(USERNAME, username), null)
						.andExpect(status().isUnauthorized())
						.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

				// Then exactly one password hash is checked, so the time taken says nothing about the account.
				verify(passwordEncoder, times(1)).matches(any(), any());
			}
		}
	}
}
