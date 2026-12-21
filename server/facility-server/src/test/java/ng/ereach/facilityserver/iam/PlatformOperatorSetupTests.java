package ng.ereach.facilityserver.iam;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.LuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import ng.ereach.facilityserver.PostgresIntegrationTest;
import ng.ereach.facilityserver.iam.security.MfaSecretCipher;
import ng.ereach.facilityserver.iam.services.AuthenticatorSecretGenerator;
import ng.ereach.facilityserver.iam.services.AuthenticatorSecretGenerator.Algorithm;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.SystemActors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Parts D and E of ER-007, part 1: the installer's first-run step, through the setup endpoints of D-029,
 * against the real application and PostgreSQL: the start screen's "set up a new facility server" path (D-031). Written before the endpoints exist, so every case fails
 * until they do.
 *
 * <p>Every request carries a new Idempotency-Key and a CSRF token; there is no setup code (D-031). Time starts at
 * 01/11/2026 09:00 UTC and stands still unless a case moves it, so authenticator codes and the backoff are exact.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class PlatformOperatorSetupTests extends PostgresIntegrationTest {

	/** The fixed moment of every case, and its 30-second authenticator time step. */
	static final Instant NOW = Instant.parse("2026-11-01T09:00:00Z");
	static final long NOW_STEP = NOW.getEpochSecond() / 30;

	/** The operator of every case: Amina Bello. */
	static final String FULL_NAME = "Amina Bello";
	static final String USERNAME = "amina.bello";
	static final String EMAIL = "amina.bello@primexhospital.ng";
	static final String PHONE = "+2348031234567";
	static final String PASSWORD = "Ikeja-General-26";
	static final String PIN = "4821";

	private static final String SETUP = "/api/v1/setup/platform-operator";
	private static final String SIGN_IN = "/api/v1/auth/sign-in";
	private static final String MFA = "/api/v1/auth/mfa/setup";
	private static final String CONFIRM = "/api/v1/auth/mfa/confirm";

	/** The operator's server session, from signing in with the password; renewed whenever the server renews it. */
	private Cookie session;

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

	@Autowired
	MfaSecretCipher secretCipher;

	@BeforeEach
	void startFromANewServer() {
		clock.moveTo(NOW);
		// As the table owner: empty everything that refers to a person or a facility, then remove every
		// person account, so only the four system actors remain (D-017, D-030).
		JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(databaseUrl, "ereach_owner", "ereach_owner"));
		owner.execute("TRUNCATE audit_event, idempotency_record, invitation, sign_in_throttle, mfa_challenge, mfa_method, practitioner_profile, role_assignment, "
				+ "facility_membership, user_security_key, facility_setting, clinic, facility, lga, state");
		owner.update("DELETE FROM user_account WHERE kind = 'person'");
		session = null;
	}

	// ------------------------------------------------------------------ requests

	/** The JSON the setup screen sends; a null value is left out, as a screen that never asked for it would. */
	private static String operator(String fullName, String username, String email, String password, String pin) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("fullName", fullName);
		body.put("username", username);
		if (email != null) {
			body.put("email", email);
		}
		body.put("phone", PHONE);
		body.put("password", password);
		body.put("pin", pin);
		return JsonMapper.builder().build().writeValueAsString(body);
	}

	private ResultActions postAsInstaller(String path, String json) throws Exception {
		return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json)
				.header("Idempotency-Key", Ids.newId().toString()).with(csrf()));
	}

	private ResultActions createOperator(String json) throws Exception {
		return postAsInstaller(SETUP, json);
	}

	/** MFA setup happens after the operator signs in with the password (D-036). */
	private ResultActions startSetup(String method) throws Exception {
		return postInSession(MFA, "{\"method\": \"" + method + "\"}");
	}

	private ResultActions confirm(String code) throws Exception {
		return postInSession(CONFIRM, "{\"method\": \"totp\", \"code\": \"" + code + "\"}");
	}

	/** Signs the operator in with the password the first time it is needed, then sends the request in that session. */
	private ResultActions postInSession(String path, String json) throws Exception {
		if (session == null) {
			session = postAsInstaller(SIGN_IN, "{\"username\": \"" + USERNAME + "\", \"password\": \"" + PASSWORD + "\"}")
					.andExpect(status().isOk())
					.andReturn().getResponse().getCookie("SESSION");
		}
		ResultActions result = mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json)
				.header("Idempotency-Key", Ids.newId().toString()).with(csrf()).cookie(session));
		Cookie renewed = result.andReturn().getResponse().getCookie("SESSION");
		if (renewed != null && !renewed.getValue().isEmpty()) {
			session = renewed;
		}
		return result;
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

	/** Lets a delay of the backoff run out, measured by the server's fixed clock. */
	private void expireDelay() {
		jdbcTemplate.update("UPDATE sign_in_throttle SET blocked_until = ? WHERE username = ?",
				Timestamp.from(NOW.minusSeconds(1)), USERNAME);
	}

	/** Gives the account an MFA deadline 30 days away, as a role that is not elevated would have (D-028). */
	private void moveMfaDeadlineToLater() {
		jdbcTemplate.execute("SELECT set_config('app.user_id', '" + SystemActors.INSTALLER.uuid() + "', true); "
				+ "UPDATE user_account SET mfa_required_by = '" + NOW.plus(Duration.ofDays(30)) + "' WHERE kind = 'person'");
	}

	/** The authenticator code an app holding this manual key shows at the given time step. */
	private static String codeFor(String manualEntryKey, long step) {
		return AuthenticatorSecretGenerator.generateCode(
				AuthenticatorSecretGenerator.decodeBase32(manualEntryKey), step, Algorithm.SHA1, 6);
	}

	private static String read(ResultActions result, String jsonPath) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), jsonPath);
	}

	private long liveOperators() {
		return jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM user_account WHERE kind = 'person' AND is_platform_operator AND deleted_at IS NULL
				""", Long.class);
	}

	private long personAccounts() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_account WHERE kind = 'person'", Long.class);
	}

	// ------------------------------------------------------------------ part D: the installer step

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F1, D-008, D-009, D-023, D-028</p>
	 */
	@Test
	@DisplayName("TC-007-34 | The step creates the first operator: a person, active, flagged, authored by the installer")
	void stepCreatesTheFirstOperator() throws Exception {
		// Given a new server, where only the four system actors exist.

		// When the step runs with the operator's details.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.username").value(USERNAME))
				.andExpect(jsonPath("$.fullName").value(FULL_NAME))
				.andExpect(jsonPath("$.email").value(EMAIL));

		// Then one live person account holds the details, is an operator, needs MFA now, and was written by the INSTALLER.
		Map<String, Object> row = jdbcTemplate.queryForMap("""
				SELECT full_name, username, email, phone, status, is_platform_operator, must_change_password,
				       created_by, updated_by
				FROM user_account WHERE kind = 'person' AND deleted_at IS NULL
				""");
		assertEquals(FULL_NAME, row.get("full_name"));
		assertEquals(USERNAME, row.get("username"));
		assertEquals(EMAIL, row.get("email"));
		assertEquals(PHONE, row.get("phone"));
		assertEquals("active", row.get("status"));
		assertEquals(true, row.get("is_platform_operator"));
		assertEquals(false, row.get("must_change_password"));
		assertEquals(SystemActors.INSTALLER.uuid(), row.get("created_by"));
		assertEquals(SystemActors.INSTALLER.uuid(), row.get("updated_by"));
		assertEquals(NOW, jdbcTemplate.queryForObject(
				"SELECT mfa_required_by FROM user_account WHERE kind = 'person'", OffsetDateTime.class).toInstant());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-021</p>
	 */
	@Test
	@DisplayName("TC-007-35 | A username is stored exactly as typed")
	void usernameIsStoredAsTyped() throws Exception {
		// Given a new server.

		// When the step runs with the username Amina.Bello.
		createOperator(operator(FULL_NAME, "Amina.Bello", EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// Then it is stored with its capitals.
		assertEquals("Amina.Bello",
				jdbcTemplate.queryForObject("SELECT username FROM user_account WHERE kind = 'person'", String.class));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, ADR-007</p>
	 */
	@Test
	@DisplayName("TC-007-36 | The password is kept only as an Argon2id hash")
	void passwordIsKeptOnlyAsAnArgon2idHash() throws Exception {
		// Given a new server.

		// When the step runs.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// Then the stored value is an Argon2id hash of the password, not the password.
		String hash = jdbcTemplate.queryForObject("SELECT password_hash FROM user_account WHERE kind = 'person'", String.class);
		assertNotNull(hash);
		assertTrue(hash.startsWith("$argon2id$"), hash);
		assertNotEquals(PASSWORD, hash);
		assertTrue(Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().matches(PASSWORD, hash));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, ADR-007</p>
	 */
	@Test
	@DisplayName("TC-007-37 | The PIN is kept only as an Argon2id hash")
	void pinIsKeptOnlyAsAnArgon2idHash() throws Exception {
		// Given a new server.

		// When the step runs.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// Then the stored value is an Argon2id hash of the PIN, not the PIN.
		String hash = jdbcTemplate.queryForObject("SELECT pin_hash FROM user_account WHERE kind = 'person'", String.class);
		assertTrue(hash.startsWith("$argon2id$"), hash);
		assertNotEquals(PIN, hash);
		assertTrue(Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().matches(PIN, hash));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 (at least 10 characters), PRD section 10</p>
	 */
	@Test
	@DisplayName("TC-007-38 | A password shorter than 10 characters is refused, without echoing it")
	void shortPasswordIsRefused() throws Exception {
		// Given a new server, and a 9-character password.
		String shortPassword = "Ikeja-26!";

		// When the step runs with it.
		ResultActions result = createOperator(operator(FULL_NAME, USERNAME, EMAIL, shortPassword, PIN))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[*].field", hasItem("password")));

		// Then the password is nowhere in the answer, and nothing was saved.
		assertFalse(result.andReturn().getResponse().getContentAsString().contains(shortPassword));
		assertEquals(0, personAccounts());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 (a 4 to 6 digit PIN)</p>
	 */
	@Test
	@DisplayName("TC-007-39 | A PIN must be 4 to 6 digits")
	void pinMustBeFourToSixDigits() throws Exception {
		// Given a new server, and PINs that are too short, too long and not all digits.
		String[] refused = {"482", "4821503", "48a1"};

		for (String pin : refused) {
			// When the step runs with each.
			ResultActions result = createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, pin))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
					.andExpect(jsonPath("$.errors[*].field", hasItem("pin")));

			// Then it is refused without the PIN in the answer.
			assertFalse(result.andReturn().getResponse().getContentAsString().contains("\"" + pin + "\""), pin);
		}
		// And nothing was saved.
		assertEquals(0, personAccounts());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-022, PRD section 10</p>
	 */
	@Test
	@DisplayName("TC-007-40 | Name, username and email are checked before anything is saved")
	void nameUsernameAndEmailAreCheckedFirst() throws Exception {
		// Given a new server, and four bodies that each break one rule.
		Map<String, String> bodies = new LinkedHashMap<>();
		bodies.put("fullName", operator("   ", USERNAME, EMAIL, PASSWORD, PIN));
		bodies.put("username", operator(FULL_NAME, "amina bello", EMAIL, PASSWORD, PIN));
		bodies.put("email", operator(FULL_NAME, USERNAME, null, PASSWORD, PIN));
		bodies.put("email ", operator(FULL_NAME, USERNAME, "amina", PASSWORD, PIN));

		for (Map.Entry<String, String> body : bodies.entrySet()) {
			// When the step runs with each.
			// Then it is a validation problem naming the field, never a 500 from a database check.
			createOperator(body.getValue())
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
					.andExpect(jsonPath("$.errors[*].field", hasItem(body.getKey().trim())));
		}
		// And nothing was saved.
		assertEquals(0, personAccounts());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-021, D-025</p>
	 */
	@Test
	@DisplayName("TC-007-41 | A taken username gets USERNAME_TAKEN, without repeating the username")
	void takenUsernameHasItsOwnAnswer() throws Exception {
		// Given a new server, whose system actor system.installer already holds that username ignoring case.

		// When the step runs with the username System.Installer.
		ResultActions result = createOperator(operator(FULL_NAME, "System.Installer", EMAIL, PASSWORD, PIN))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("USERNAME_TAKEN"))
				.andExpect(jsonPath("$.detail").value("That username is not available. Choose another."));

		// Then the answer does not repeat the username, and nothing was saved.
		assertFalse(result.andReturn().getResponse().getContentAsString().toLowerCase().contains("system.installer"));
		assertEquals(0, personAccounts());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F1 acceptance criterion 1, D-008, D-029</p>
	 */
	@Test
	@DisplayName("TC-007-42 | Once the first operator is confirmed, the step cannot make a second one")
	void noSecondOperatorAfterTheFirstIsConfirmed() throws Exception {
		// Given a confirmed operator.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String key = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");
		confirm(codeFor(key, NOW_STEP)).andExpect(status().isOk());

		// When the step runs again with another username and email.
		createOperator(operator("Chidi Okafor", "chidi.okafor", "chidi.okafor@primexhospital.ng", PASSWORD, PIN))
				// Then it is not found, and there is still exactly one operator.
				.andExpect(status().isNotFound());
		assertEquals(1, liveOperators());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-008, D-009</p>
	 */
	@Test
	@DisplayName("TC-007-43 | The five system accounts do not count as operators")
	void systemAccountsDoNotCountAsOperators() throws Exception {
		// Given a new server with its five system actors.
		assertEquals(5, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_account WHERE kind = 'system'", Long.class));

		// When the step runs.
		// Then it goes ahead.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-008, D-024</p>
	 */
	@Test
	@DisplayName("TC-007-44 | Two runs at the same moment leave exactly one operator")
	void twoRunsAtOnceLeaveOneOperator() throws Exception {
		// Given a new server, and two runs held at a starting line.
		CountDownLatch startingLine = new CountDownLatch(1);
		List<Future<Integer>> runs = new ArrayList<>();
		try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
			for (String name : List.of("amina.bello", "chidi.okafor")) {
				runs.add(threads.submit(() -> {
					startingLine.await();
					return createOperator(operator(FULL_NAME, name, name + "@primexhospital.ng", PASSWORD, PIN))
							.andReturn().getResponse().getStatus();
				}));
			}

			// When both start at once.
			startingLine.countDown();

			// Then each answers 201 or 409, and exactly one live operator account exists.
			for (Future<Integer> run : runs) {
				int status = run.get();
				assertTrue(status == 201 || status == 409, "Unexpected status " + status);
			}
		}
		assertEquals(1, liveOperators());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-024</p>
	 */
	@Test
	@DisplayName("TC-007-45 | A run abandoned before MFA was confirmed can be done again")
	void abandonedRunCanBeDoneAgain() throws Exception {
		// Given a run that created the operator but never confirmed MFA.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// When the step runs again with the same username and email.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// Then the first account is soft-deleted and the second is the only live operator.
		assertEquals(1, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM user_account WHERE kind = 'person' AND deleted_at IS NOT NULL", Long.class));
		assertEquals(1, liveOperators());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-014, D-026, transcript of 01/11/2026</p>
	 */
	@Test
	@DisplayName("TC-007-46 | Authenticator setup answers with a QR image and a manual key, and nothing else")
	void authenticatorSetupAnswersWithAQrCodeAndAKey() throws Exception {
		// Given the operator has been created.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// When authenticator setup starts.
		// Then the answer is pending, holds a PNG data URI and a 32-character Base32 key, and no other method's fields.
		startSetup("totp")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.method").value("totp"))
				.andExpect(jsonPath("$.status").value("PENDING_CONFIRMATION"))
				.andExpect(jsonPath("$.qrCodeImage", startsWith("data:image/png;base64,")))
				.andExpect(jsonPath("$.manualEntryKey", matchesPattern("^[A-Z2-7]{32}$")))
				.andExpect(jsonPath("$.codeSentTo").doesNotExist())
				.andExpect(jsonPath("$.codeExpiresAt").doesNotExist())
				.andExpect(jsonPath("$.passkeyOptions").doesNotExist());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-014, D-027, A1</p>
	 */
	@Test
	@DisplayName("TC-007-47 | The QR code holds the operator's provisioning URI")
	void qrCodeHoldsTheProvisioningUri() throws Exception {
		// Given the setup answer.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		ResultActions setup = startSetup("totp").andExpect(status().isOk());
		String key = read(setup, "$.manualEntryKey");
		String image = read(setup, "$.qrCodeImage");

		// When the PNG is decoded with ZXing.
		byte[] png = Base64.getDecoder().decode(image.substring("data:image/png;base64,".length()));
		BufferedImage picture = ImageIO.read(new ByteArrayInputStream(png));
		int[] pixels = picture.getRGB(0, 0, picture.getWidth(), picture.getHeight(), null, 0, picture.getWidth());
		LuminanceSource luminance = new RGBLuminanceSource(picture.getWidth(), picture.getHeight(), pixels);
		String uri = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(luminance))).getText();

		// Then it is the operator's URI, with the manual key as its secret.
		assertEquals("otpauth://totp/e-Reach:amina.bello?secret=" + key
				+ "&issuer=e-Reach&algorithm=SHA1&digits=6&period=30", uri);
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-013, D-014</p>
	 */
	@Test
	@DisplayName("TC-007-48 | Setup stores the secret encrypted, and the method stays pending")
	void setupStoresTheSecretEncryptedAndPending() throws Exception {
		// Given the setup answer.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String key = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");

		// When mfa_method is read.
		List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
				SELECT type, secret_encrypted, confirmed_at, last_used_step, created_by
				FROM mfa_method WHERE deleted_at IS NULL
				""");

		// Then there is one pending authenticator, whose stored secret decrypts to the key the user was shown,
		// written by the operator's own signed-in session.
		assertEquals(1, rows.size());
		Map<String, Object> row = rows.getFirst();
		assertEquals("totp", row.get("type"));
		assertArrayEquals(AuthenticatorSecretGenerator.decodeBase32(key), secretCipher.decrypt((byte[]) row.get("secret_encrypted")));
		assertNull(row.get("confirmed_at"));
		assertNull(row.get("last_used_step"));
		assertEquals(jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE kind = 'person'", UUID.class),
				row.get("created_by"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-014</p>
	 */
	@Test
	@DisplayName("TC-007-49 | Starting setup again replaces the pending secret")
	void startingSetupAgainReplacesThePendingSecret() throws Exception {
		// Given a pending authenticator.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String oldKey = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");

		// When setup starts again.
		String newKey = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");

		// Then there is still one method, with a new key, and the old key's code no longer confirms.
		assertNotEquals(oldKey, newKey);
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM mfa_method WHERE deleted_at IS NULL", Long.class));
		confirm(codeFor(oldKey, NOW_STEP))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MFA_CODE"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2, D-024, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-50 | A confirmed authenticator cannot be set up again")
	void confirmedAuthenticatorCannotBeSetUpAgain() throws Exception {
		// Given the operator's confirmed authenticator.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String key = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");
		confirm(codeFor(key, NOW_STEP)).andExpect(status().isOk());
		byte[] storedBefore = jdbcTemplate.queryForObject("SELECT secret_encrypted FROM mfa_method", byte[].class);

		// When setup starts again.
		startSetup("totp")
				// Then it is already set up, and the stored secret is unchanged.
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MFA_ALREADY_CONFIGURED"));
		assertArrayEquals(storedBefore, jdbcTemplate.queryForObject("SELECT secret_encrypted FROM mfa_method", byte[].class));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-013, D-014, D-024</p>
	 */
	@Test
	@DisplayName("TC-007-51 | The first correct code confirms the authenticator and finishes the step")
	void firstCorrectCodeFinishesTheStep() throws Exception {
		// Given a pending authenticator.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String key = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");

		// When the current code is confirmed.
		confirm(codeFor(key, NOW_STEP))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.method").value("totp"))
				.andExpect(jsonPath("$.status").value("CONFIRMED"));

		// Then the method records the moment and the step, so the same code can never be used again.
		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT last_used_step FROM mfa_method");
		assertEquals(NOW_STEP, ((Number) row.get("last_used_step")).longValue());
		assertEquals(NOW, jdbcTemplate.queryForObject("SELECT confirmed_at FROM mfa_method", OffsetDateTime.class).toInstant());
		assertEquals(NOW, jdbcTemplate.queryForObject("SELECT last_used_at FROM mfa_method", OffsetDateTime.class).toInstant());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-014</p>
	 */
	@Test
	@DisplayName("TC-007-52 | A wrong code leaves the authenticator pending and the step open")
	void wrongCodeLeavesSetupPending() throws Exception {
		// Given a pending authenticator, and a six-digit code that no step in the drift window produces.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String key = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");
		List<String> window = List.of(codeFor(key, NOW_STEP - 1), codeFor(key, NOW_STEP), codeFor(key, NOW_STEP + 1));
		String wrongCode = "000000";
		for (int candidate = 1; window.contains(wrongCode); candidate++) {
			wrongCode = String.format("%06d", candidate);
		}

		// When it is confirmed.
		confirm(wrongCode)
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MFA_CODE"));

		// Then nothing is confirmed, and setup can still be started.
		assertNull(jdbcTemplate.queryForObject("SELECT confirmed_at FROM mfa_method", OffsetDateTime.class));
		assertNull(jdbcTemplate.queryForObject("SELECT last_used_step FROM mfa_method", Long.class));
		startSetup("totp").andExpect(status().isOk());
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-014 (one step of drift either way)</p>
	 */
	@Test
	@DisplayName("TC-007-53 | Confirmation accepts the previous step's code but not one two steps old")
	void confirmationAllowsOneStepOfDrift() throws Exception {
		// Given a pending authenticator.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String key = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");

		// When the code from two steps ago is confirmed, then the code from the previous step.
		confirm(codeFor(key, NOW_STEP - 2))
				// Then the first is refused and the second confirms.
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MFA_CODE"));
		confirm(codeFor(key, NOW_STEP - 1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: PRD section 10</p>
	 */
	@Test
	@DisplayName("TC-007-55 | Confirming a code before any setup is a 404")
	void confirmingWithNoSetupIsNotFound() throws Exception {
		// Given the operator has been created, with no MFA method.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// When a code is confirmed.
		confirm("123456")
				// Then there is nothing to confirm.
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-026</p>
	 */
	@Test
	@DisplayName("TC-007-56 | Every MFA method can be asked for; the unbuilt ones answer 501, an unknown one 400")
	void everyMethodCanBeAskedFor() throws Exception {
		// Given the operator has been created.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());

		// When setup starts with email, with passkey, and with sms.
		// Then email and passkey are not available yet, and sms is not a method at all.
		startSetup("email")
				.andExpect(status().isNotImplemented())
				.andExpect(jsonPath("$.code").value("MFA_METHOD_NOT_AVAILABLE"));
		startSetup("passkey")
				.andExpect(status().isNotImplemented())
				.andExpect(jsonPath("$.code").value("MFA_METHOD_NOT_AVAILABLE"));
		startSetup("sms")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MFA_METHOD_NOT_SUPPORTED"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2 acceptance criterion ("no password, PIN or TOTP secret appears in logs")</p>
	 */
	@Test
	@DisplayName("TC-007-57 | Nothing secret reaches the logs during the whole step")
	void nothingSecretReachesTheLogs(CapturedOutput output) throws Exception {
		// Given log output captured from here on, and a PIN unlikely to appear in a log by chance.
		String pin = "830197";

		// When the whole step runs, from the account to the confirmed authenticator.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, pin)).andExpect(status().isCreated());
		ResultActions setup = startSetup("totp").andExpect(status().isOk());
		String key = read(setup, "$.manualEntryKey");
		String image = read(setup, "$.qrCodeImage");
		confirm(codeFor(key, NOW_STEP)).andExpect(status().isOk());

		// Then the captured output holds none of the secrets.
		String logs = output.getAll();
		assertFalse(logs.contains(PASSWORD), "The password reached the logs");
		assertFalse(logs.contains(pin), "The PIN reached the logs");
		assertFalse(logs.contains(key), "The authenticator key reached the logs");
		assertFalse(logs.contains("otpauth://"), "A provisioning URI reached the logs");
		assertFalse(logs.contains(image.substring(22, 82)), "The QR image reached the logs");
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F2</p>
	 */
	@Test
	@DisplayName("TC-007-58 | The creation answer holds no password, PIN or hash")
	void creationAnswerHoldsNoSecrets() throws Exception {
		// Given a new server.

		// When the step runs.
		String answer = createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

		// Then none of the secrets, nor their hashes, are in it.
		assertFalse(answer.contains(PASSWORD));
		assertFalse(answer.contains("\"" + PIN + "\""));
		assertFalse(answer.contains("$argon2id$"));
		assertFalse(answer.toLowerCase().contains("hash"));
	}

	// ------------------------------------------------------------------ part E: the way in

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: F1 acceptance criterion 1, D-029, D-031, D-036</p>
	 */
	@Test
	@DisplayName("TC-007-59 | Once the first operator is confirmed, setup is closed and MFA setup needs a session")
	void everySetupEndpointClosesAfterTheFirstOperator() throws Exception {
		// Given a confirmed operator.
		createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		String key = read(startSetup("totp").andExpect(status().isOk()), "$.manualEntryKey");
		confirm(codeFor(key, NOW_STEP)).andExpect(status().isOk());

		// When setup is called, and MFA setup and confirmation are called without a session.
		// Then setup is not found, and the MFA endpoints need a sign-in.
		createOperator(operator("Chidi Okafor", "chidi.okafor", "chidi.okafor@primexhospital.ng", PASSWORD, PIN))
				.andExpect(status().isNotFound());
		postAsInstaller(MFA, "{\"method\": \"totp\"}")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
		postAsInstaller(CONFIRM, "{\"method\": \"totp\", \"code\": \"" + codeFor(key, NOW_STEP + 1) + "\"}")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: D-029 (setup answers hold secrets)</p>
	 */
	@Test
	@DisplayName("TC-007-60 | Every setup answer says Cache-Control: no-store")
	void setupAnswersAreNeverCached() throws Exception {
		// Given a new server.

		// When the step runs from the account to the confirmation.
		ResultActions created = createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN)).andExpect(status().isCreated());
		ResultActions setup = startSetup("totp").andExpect(status().isOk());
		ResultActions confirmed = confirm(codeFor(read(setup, "$.manualEntryKey"), NOW_STEP)).andExpect(status().isOk());

		// Then no answer may be cached.
		for (ResultActions answer : List.of(created, setup, confirmed)) {
			String cacheControl = answer.andReturn().getResponse().getHeader("Cache-Control");
			assertNotNull(cacheControl);
			assertTrue(cacheControl.contains("no-store"), cacheControl);
		}
	}

	/**
	 * <p>Level: API</p>
	 * <p>Traces to: PRD section 10, ADR-019</p>
	 */
	@Test
	@DisplayName("TC-007-61 | A refused step answers with the shared RFC 9457 problem")
	void refusalsKeepTheSharedProblemShape() throws Exception {
		// Given a new server, whose system actor holds the username system.installer.

		// When the step runs with that username.
		createOperator(operator(FULL_NAME, "system.installer", EMAIL, PASSWORD, PIN))
				// Then the answer is one problem with every member.
				.andExpect(status().isConflict())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://ereach.ng/problems/username-taken"))
				.andExpect(jsonPath("$.title").isNotEmpty())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.detail").isNotEmpty())
				.andExpect(jsonPath("$.instance", startsWith("urn:uuid:")))
				.andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));
	}

	@Nested
	@Import(TestClock.class) // a nested class does not pick up the outer test configuration by itself
	class SignIn {

		@BeforeEach
		void createPersonAccount() throws Exception {
			createOperator(operator(FULL_NAME, USERNAME, EMAIL, PASSWORD, PIN))
					.andExpect(status().isCreated());
		}

		@Test
		@DisplayName("TC-007-68 | Sign-in accepts the username without changing its case")
		void signInAcceptsUsernameIgnoringCase() throws Exception {
			// Given an active person account with a password.

			// When the username is submitted with different casing.
			mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"AMINA.BELLO","password":"Ikeja-General-26"}
									""")
							.with(csrf()))
					// Then a server session is created; the operator needs MFA at once, so MFA setup comes next.
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.next").value("MFA_SETUP"))
					.andExpect(cookie().exists("SESSION"));
		}

		@Test
		@DisplayName("TC-007-69 | Wrong credentials use one generic problem")
		void wrongCredentialsUseOneGenericProblem() throws Exception {
			// Given an active person account.
			var wrongPassword = mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"amina.bello","password":"wrong-password"}
									""")
							.with(csrf()))
					// When the password is wrong.
					.andExpect(status().isUnauthorized())
					// Then the shared generic problem is returned.
					.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
					.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
					.andReturn().getResponse().getContentAsString();

			var unknownUser = mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"nobody","password":"wrong-password"}
									""")
							.with(csrf()))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
					.andReturn().getResponse().getContentAsString();

			assertEquals(wrongPassword.replaceAll("\"instance\":\"urn:uuid:[^\"]+\"", "\"instance\":\"same\""),
					unknownUser.replaceAll("\"instance\":\"urn:uuid:[^\"]+\"", "\"instance\":\"same\""));
		}

		@Test
		@DisplayName("TC-007-70 | The first wrong password starts the exponential backoff")
		void firstWrongPasswordStartsBackoff() throws Exception {
			// Given an active person account and no throttle row.

			// When the first wrong password is submitted.
			mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"AMINA.BELLO","password":"wrong-password"}
									""")
							.with(csrf()))
					.andExpect(status().isUnauthorized());

			// Then the first delay is 15 seconds.
			var state = jdbcTemplate.queryForMap(
					"SELECT failed_count, first_failed_at, blocked_until FROM sign_in_throttle WHERE username = ?",
					USERNAME);
			assertEquals(1, state.get("failed_count"));
			Instant firstFailedAt = ((java.sql.Timestamp) state.get("first_failed_at")).toInstant();
			Instant blockedUntil = ((java.sql.Timestamp) state.get("blocked_until")).toInstant();
			assertEquals(15, blockedUntil.getEpochSecond() - firstFailedAt.getEpochSecond());
		}

		@Test
		@DisplayName("TC-007-71 | A successful sign-in resets the throttle")
		void successfulSignInResetsThrottle() throws Exception {
			// Given an account whose MFA deadline is 30 days away, and a failed attempt whose delay has expired.
			moveMfaDeadlineToLater();
			mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"amina.bello","password":"wrong-password"}
									""")
							.with(csrf()))
					.andExpect(status().isUnauthorized());
			expireDelay();

			// When valid credentials are submitted.
			mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"amina.bello","password":"Ikeja-General-26"}
									""")
							.with(csrf()))
					// Then the sign-in finishes and the throttle row is removed.
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.next").value("SIGNED_IN"));

			assertEquals(0, jdbcTemplate.queryForObject(
					"SELECT COUNT(*) FROM sign_in_throttle WHERE username = ?", Integer.class, USERNAME));
		}

		@Test
		@DisplayName("TC-007-72 | The account is never locked by password failures")
		void passwordFailuresNeverSuspendAccount() throws Exception {
			// Given an active person account.

			// When wrong passwords are submitted repeatedly.
			for (int i = 0; i < 6; i++) {
				mockMvc.perform(post(SIGN_IN)
								.contentType(MediaType.APPLICATION_JSON)
								.content("""
										{"username":"amina.bello","password":"wrong-password"}
										""")
								.with(csrf()))
						.andExpect(status().isUnauthorized());
			}

			// Then the account remains active; only throttle state changes.
			assertEquals("active", jdbcTemplate.queryForObject(
					"SELECT status FROM user_account WHERE lower(username) = lower(?)", String.class, USERNAME));
		}

		private static final String WRONG = "{\"username\": \"amina.bello\", \"password\": \"wrong-password\"}";
		private static final String RIGHT = "{\"username\": \"amina.bello\", \"password\": \"Ikeja-General-26\"}";

		private void wrongPassword() throws Exception {
			postAsInstaller(SIGN_IN, WRONG)
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
		}

		/** Sends this many wrong passwords, waiting each delay out, and stops at the moment of the last one. */
		private void failTimes(int failures) throws Exception {
			for (int failure = 1; failure <= failures; failure++) {
				if (failure > 1) {
					clock.moveTo(blockedUntil());
				}
				wrongPassword();
			}
		}

		private Map<String, Object> throttle() {
			return jdbcTemplate.queryForMap("SELECT failed_count, last_failed_at, blocked_until "
					+ "FROM sign_in_throttle WHERE username = ?", USERNAME);
		}

		private Instant blockedUntil() {
			return ((Timestamp) throttle().get("blocked_until")).toInstant();
		}

		private void assertThrottle(int expectedFailures, long expectedDelaySeconds) {
			assertEquals(expectedFailures, throttle().get("failed_count"));
			assertEquals(clock.instant().plusSeconds(expectedDelaySeconds), blockedUntil());
		}

		@Test
		@DisplayName("TC-007-73 | Password backoff doubles when each delay is really waited out")
		void passwordBackoffDoublesThroughFiveFailures() throws Exception {
			// Given an active person account.
			long[] expectedDelays = {15, 30, 60, 120, 240};

			for (int failure = 1; failure <= expectedDelays.length; failure++) {
				// When a wrong password is sent at the moment the delay before it ends.
				wrongPassword();

				// Then the delay doubles with each failure.
				assertThrottle(failure, expectedDelays[failure - 1]);
				clock.moveTo(blockedUntil());
			}
		}

		@Test
		@DisplayName("TC-007-74 | A sixth failure waits another 240 seconds")
		void sixthFailureWaitsAnother240Seconds() throws Exception {
			// Given five failures, and the clock at the end of the fifth delay.
			failTimes(5);
			clock.moveTo(blockedUntil());

			// When a sixth wrong password is sent.
			wrongPassword();

			// Then it waits 240 seconds again, and the account stays active.
			assertThrottle(6, 240);
			assertEquals("active", jdbcTemplate.queryForObject(
					"SELECT status FROM user_account WHERE lower(username) = lower(?)", String.class, USERNAME));
		}

		@Test
		@DisplayName("TC-007-92 | After five failures the right password works once the delay has run out")
		void rightPasswordWorksAfterTheFifthDelay() throws Exception {
			// Given an account whose MFA deadline is 30 days away, and five failures.
			moveMfaDeadlineToLater();
			failTimes(5);
			Instant endOfDelay = blockedUntil();

			// When the right password is sent one second before the delay ends, then it is refused.
			clock.moveTo(endOfDelay.minusSeconds(1));
			postAsInstaller(SIGN_IN, RIGHT)
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

			// And when it is sent as the delay ends, then sign-in finishes and the throttle row is gone.
			clock.moveTo(endOfDelay);
			postAsInstaller(SIGN_IN, RIGHT)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.next").value("SIGNED_IN"));
			assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sign_in_throttle", Integer.class));
		}

		@Test
		@DisplayName("TC-007-93 | The count starts over after 15 minutes without a failure")
		void countStartsOverAfterFifteenQuietMinutes() throws Exception {
			// Given three password failures, and the clock 15 minutes after the last.
			failTimes(3);
			clock.moveForward(Duration.ofMinutes(15));

			// When a wrong password is sent.
			wrongPassword();

			// Then it counts as the first failure.
			assertThrottle(1, 15);
		}

		@Test
		@DisplayName("TC-007-94 | The count is kept until the 15 minutes are complete")
		void countIsKeptUntilFifteenMinutesAreComplete() throws Exception {
			// Given three password failures, and the clock one second short of 15 minutes after the last.
			failTimes(3);
			clock.moveForward(Duration.ofMinutes(15).minusSeconds(1));

			// When a wrong password is sent.
			wrongPassword();

			// Then it counts as the fourth failure.
			assertThrottle(4, 120);
		}

		@Test
		@DisplayName("TC-007-95 | An attempt during a delay is not a failure")
		void attemptDuringADelayIsNotAFailure() throws Exception {
			// Given one password failure, and the clock 5 seconds later.
			failTimes(1);
			Map<String, Object> before = throttle();
			clock.moveForward(Duration.ofSeconds(5));

			// When a wrong password is sent.
			wrongPassword();

			// Then the count, the last failure and the delay are unchanged.
			assertEquals(before, throttle());
		}

		@Test
		@DisplayName("TC-007-102 | Wrong first passwords sent together count as one attempt")
		void wrongFirstPasswordsTogetherCountOnce() throws Exception {
			// Given an active person account and no throttle row.

			// When ten wrong passwords are sent at the same moment.
			List<Integer> statuses = tenAtOnce(() -> postAsInstaller(SIGN_IN, WRONG).andReturn().getResponse().getStatus());

			// Then all ten get the same 401, and one failure is counted.
			assertEquals(Collections.nCopies(10, 401), statuses);
			assertThrottle(1, 15);
		}

		@Test
		@DisplayName("TC-007-75 | Throttle state is isolated by client IP")
		void throttleStateIsIsolatedByClientIp() throws Exception {
			// Given a wrong password from the default client IP.
			mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"amina.bello","password":"wrong-password"}
									""")
							.with(csrf()))
					.andExpect(status().isUnauthorized());

			// When the same username is tried from another client IP.
			mockMvc.perform(post(SIGN_IN)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"AMINA.BELLO","password":"Ikeja-General-26"}
									""")
							.with(csrf())
							.with(request -> {
								request.setRemoteAddr("192.0.2.10");
								return request;
							}))
					// Then that IP is not blocked by the first IP's failure.
					.andExpect(status().isOk());
		}
	}

}
