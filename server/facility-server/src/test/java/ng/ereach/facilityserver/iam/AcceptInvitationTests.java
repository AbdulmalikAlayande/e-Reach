package ng.ereach.facilityserver.iam;

import com.jayway.jsonpath.JsonPath;
import ng.ereach.facilityserver.OperatorSession;
import ng.ereach.facilityserver.PostgresIntegrationTest;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.SystemActors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-007, part 4: a person with a joining code makes their own account, through the real endpoint and PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AcceptInvitationTests extends PostgresIntegrationTest {

	private static final String PASSWORD = "Isolo-Admin-2026";

	@Value("${spring.datasource.url}")
	String databaseUrl;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TransactionTemplate transaction;

	private OperatorSession operator;
	private FacilityId isolo;

	@BeforeEach
	void signTheOperatorInAndCreateAHospital() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
		isolo = FacilityId.of(read(operator.send("/api/v1/platform/facilities", """
				{"name": "Isolo General Hospital", "type": "secondary", "stateCode": "LA", "lgaCode": "LA-ISL",
				 "hospitalNumberPrefix": "IGH"}
				""", Ids.newId().toString()).andExpect(status().isCreated()), "$.id"));
	}

	/** The operator invites someone to Isolo as facility admin, and gets the joining code. */
	private String invite(String email) throws Exception {
		return read(operator.send("/api/v1/platform/facilities/" + isolo + "/invitations", """
				{"fullName": "Bola Adeyemi", "email": "%s", "phone": "+2348031234567", "department": "Administration",
				 "validFrom": "2026-12-21", "validTo": "2027-12-20"}
				""".formatted(email), Ids.newId().toString()).andExpect(status().isCreated()), "$.joiningCode");
	}

	private ResultActions accept(String code, String username, String password, String pin) throws Exception {
		return mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON).with(csrf())
				.content("""
						{"joiningCode": "%s", "username": "%s", "password": "%s", "pin": "%s"}
						""".formatted(code, username, password, pin)));
	}

	private ResultActions accept(String code, String username) throws Exception {
		return accept(code, username, PASSWORD, "739164");
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

	private <T> T insideIsolo(Supplier<T> query) {
		return FacilityContext.callWithContext(FacilityContext.forFacility(isolo, SystemActors.INSTALLER),
				() -> transaction.execute(_ -> query.get()));
	}

	/** Person accounts, the operator included. */
	private int people() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_account WHERE kind = 'person'", Integer.class);
	}

	private void assertRefusedAsInvalid(String code) throws Exception {
		accept(code, "someone.else").andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("JOINING_CODE_INVALID"))
				.andExpect(jsonPath("$.detail").value("Check the code, or ask the person who invited you for a new one."));
	}

	@Test
	@DisplayName("TC-007-117 | An invited person makes their own account")
	void invitedPersonMakesTheirOwnAccount() throws Exception {
		// Given an invitation as facility admin.
		String code = invite("bola.adeyemi@isologh.ng");

		// When Bola accepts it.
		ResultActions answer = accept(code, "bola.adeyemi");

		// Then they have an account with the invitation's details, and no secret comes back.
		answer.andExpect(status().isCreated())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.username").value("bola.adeyemi"))
				.andExpect(jsonPath("$.fullName").value("Bola Adeyemi"))
				.andExpect(jsonPath("$.email").value("bola.adeyemi@isologh.ng"))
				.andExpect(jsonPath("$.phone").value("+2348031234567"))
				.andExpect(jsonPath("$.platformOperator").value(false))
				.andExpect(content().string(not(containsString("argon2"))));

		// And they belong to the hospital as facility admin, each row in their own name.
		UUID bola = UUID.fromString(read(answer, "$.id"));
		Map<String, Object> row = insideIsolo(() -> jdbcTemplate.queryForMap("""
				SELECT m.status, m.department, m.valid_from::text, m.valid_to::text, r.role_code, i.accepted_by, i.accepted_at,
				       u.mfa_required_by = i.accepted_at AS mfa_at_once,
				       ARRAY[u.created_by, m.created_by, r.created_by, i.updated_by] <@ ARRAY[u.id] AS own_author
				FROM user_account u JOIN facility_membership m ON m.user_account_id = u.id
				JOIN role_assignment r ON r.membership_id = m.id CROSS JOIN invitation i
				WHERE u.id = ?
				""", bola));
		assertEquals("active", row.get("status"));
		assertEquals("Administration", row.get("department"));
		assertEquals("2026-12-21", row.get("valid_from"));
		assertEquals("2027-12-20", row.get("valid_to"));
		assertEquals("facility_admin", row.get("role_code"));
		assertEquals(bola, row.get("accepted_by"));
		assertNotNull(row.get("accepted_at"));
		assertEquals(true, row.get("mfa_at_once"));
		assertEquals(true, row.get("own_author"));
	}

	@Test
	@DisplayName("TC-007-118 | The new person signs in and must set up MFA")
	void newPersonSignsInAndMustSetUpMfa() throws Exception {
		// Given Bola, who just accepted as facility admin.
		accept(invite("bola.adeyemi@isologh.ng"), "bola.adeyemi").andExpect(status().isCreated());

		// When they sign in, then MFA comes next.
		mockMvc.perform(post("/api/v1/auth/sign-in").contentType(MediaType.APPLICATION_JSON).with(csrf())
						.content("{\"username\": \"bola.adeyemi\", \"password\": \"" + PASSWORD + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.next").value("MFA_SETUP"));
	}

	@Test
	@DisplayName("TC-007-133 | The longest username can sign in")
	void longestUsernameCanSignIn() throws Exception {
		// Given a person whose username has 40 characters, the most allowed.
		String username = "bola.".repeat(8);
		accept(invite("bola.adeyemi@isologh.ng"), username).andExpect(status().isCreated());

		// When they sign in, then the session is saved, under the account's ID.
		mockMvc.perform(post("/api/v1/auth/sign-in").contentType(MediaType.APPLICATION_JSON).with(csrf())
						.content("{\"username\": \"" + username + "\", \"password\": \"" + PASSWORD + "\"}"))
				.andExpect(status().isOk());
		assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM spring_session s JOIN user_account u "
				+ "ON s.principal_name = u.id::text WHERE u.username = ?", Integer.class, username).intValue());
	}

	@Test
	@DisplayName("TC-007-119 | A code may be typed loosely")
	void codeMayBeTypedLoosely() throws Exception {
		// Given an invitation.
		String code = invite("bola.adeyemi@isologh.ng");

		// When its 16 characters are typed alone, small, with spaces, and with O and L for 0 and 1, then it works.
		String typed = code.substring(code.indexOf('/') + 1).toLowerCase().replace('-', ' ').replace('0', 'o').replace('1', 'l');
		accept(typed, "bola.adeyemi").andExpect(status().isCreated());
	}

	@Test
	@DisplayName("TC-007-120 | A code that cannot be used has one answer")
	void codeThatCannotBeUsedHasOneAnswer() throws Exception {
		// Given an unknown code and a malformed one, when each is sent, then both are refused the same way.
		assertRefusedAsInvalid("ereach.local/0000-0000-0000-0000");
		assertRefusedAsInvalid("K7QF");

		// And given one that was replaced.
		String replaced = invite("bola.adeyemi@isologh.ng");
		String expired = invite("bola.adeyemi@isologh.ng");
		assertRefusedAsInvalid(replaced);

		// And one that has expired.
		insideIsolo(() -> jdbcTemplate.update("UPDATE invitation SET expires_at = now() - interval '1 minute'"));
		assertRefusedAsInvalid(expired);

		// And one that was used.
		String used = invite("bola.adeyemi@isologh.ng");
		accept(used, "bola.adeyemi").andExpect(status().isCreated());
		assertRefusedAsInvalid(used);
		assertEquals(2, people());
	}

	@Test
	@DisplayName("TC-007-121 | A taken username does not use the code up")
	void takenUsernameDoesNotUseTheCodeUp() throws Exception {
		// Given an invitation, and the operator's username amina.bello.
		String code = invite("bola.adeyemi@isologh.ng");

		// When that username is chosen in other capitals, then it is refused without being repeated.
		accept(code, "Amina.Bello").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("USERNAME_TAKEN"))
				.andExpect(content().string(not(containsString("Amina.Bello"))));

		// And the same code still works with a free one.
		accept(code, "bola.adeyemi").andExpect(status().isCreated());
	}

	@Test
	@DisplayName("TC-007-122 | Someone with an account joins another way")
	void someoneWithAnAccountJoinsAnotherWay() throws Exception {
		// Given an invitation to the operator's own email.
		String code = invite("amina.bello@primexhospital.ng");

		// When a new account is asked for, then they are told to use the one they have.
		accept(code, "amina.second").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ACCOUNT_EXISTS"));
		assertEquals(1, people());
		assertEquals(1, insideIsolo(() -> jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM invitation WHERE accepted_at IS NULL AND deleted_at IS NULL", Integer.class)).intValue());
	}

	@Test
	@DisplayName("TC-007-123 | A code sent several times at once works once")
	void codeSentSeveralTimesAtOnceWorksOnce() throws Exception {
		// Given an invitation.
		String code = invite("bola.adeyemi@isologh.ng");
		CountDownLatch start = new CountDownLatch(1);
		List<Integer> statuses = new ArrayList<>();

		// When five requests with different usernames arrive together.
		try (ExecutorService pool = Executors.newFixedThreadPool(5)) {
			List<Future<Integer>> answers = new ArrayList<>();
			for (int i = 0; i < 5; i++) {
				String username = "bola" + i;
				answers.add(pool.submit(() -> {
					start.await();
					return accept(code, username).andReturn().getResponse().getStatus();
				}));
			}
			start.countDown();
			for (Future<Integer> answer : answers) {
				statuses.add(answer.get());
			}
		}

		// Then one gets an account, and the others are told the code is not valid.
		Collections.sort(statuses);
		assertEquals(List.of(201, 422, 422, 422, 422), statuses);
		assertEquals(2, people());
		assertEquals(1, insideIsolo(() ->
				jdbcTemplate.queryForObject("SELECT COUNT(*) FROM facility_membership", Integer.class)).intValue());
	}

	@Test
	@DisplayName("TC-007-124 | Wrong fields are refused together, and nothing secret is logged")
	void wrongFieldsAreRefusedTogetherAndNothingSecretIsLogged(CapturedOutput output) throws Exception {
		// Given an invitation.
		String code = invite("bola.adeyemi@isologh.ng");

		// When three fields are wrong, then one problem lists them.
		accept(code, "bola adeyemi", "Short-123", "739").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("username", "password", "pin")));

		// And after a right request, the log holds none of the secrets.
		accept(code, "bola.adeyemi").andExpect(status().isCreated());
		String secret = code.substring(code.indexOf('/') + 1);
		for (String hidden : new String[] {secret, secret.replace("-", ""), PASSWORD, "Short-123", "739164"}) {
			assertFalse(output.getAll().contains(hidden));
		}
	}
}
