package ng.ereach.facilityserver.iam;

import com.jayway.jsonpath.JsonPath;
import ng.ereach.facilityserver.OperatorSession;
import ng.ereach.facilityserver.PostgresIntegrationTest;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.SystemActors;
import ng.ereach.shared.id.UserId;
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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-007, part 3: the operator invites a hospital's first facility admin, through the real endpoint and PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class InviteFirstAdminTests extends PostgresIntegrationTest {

	private static final String BOLA = """
			{"fullName": "Bola Adeyemi", "email": "Bola.Adeyemi@isologh.ng", "phone": "+2348031234567",
			 "department": "Administration", "validFrom": "2026-12-21", "validTo": "2027-12-20"}
			""";
	private static final String CHIDI = """
			{"fullName": "Chidi Okafor", "email": "chidi.okafor@isologh.ng", "validFrom": "2026-12-21"}
			""";

	@Value("${spring.datasource.url}")
	String databaseUrl;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TransactionTemplate transaction;

	private OperatorSession operator;
	private UserId operatorId;
	private FacilityId isolo;

	@BeforeEach
	void signTheOperatorInAndCreateAHospital() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
		operatorId = new UserId(jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE kind = 'person'", UUID.class));
		isolo = hospital("Isolo General Hospital", "IGH");
	}

	private FacilityId hospital(String name, String prefix) throws Exception {
		return FacilityId.of(read(operator.send("/api/v1/platform/facilities", """
				{"name": "%s", "type": "secondary", "stateCode": "LA", "lgaCode": "LA-ISL", "hospitalNumberPrefix": "%s"}
				""".formatted(name, prefix), Ids.newId().toString()).andExpect(status().isCreated()), "$.id"));
	}

	private static String path(Object facilityId) {
		return "/api/v1/platform/facilities/" + facilityId + "/invitations";
	}

	private ResultActions invite(String json) throws Exception {
		return operator.send(path(isolo), json, Ids.newId().toString());
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

	private <T> T inside(FacilityId facility, Supplier<T> query) {
		return FacilityContext.callWithContext(FacilityContext.forFacility(facility, operatorId),
				() -> transaction.execute(_ -> query.get()));
	}

	private int liveInvitations() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM invitation WHERE deleted_at IS NULL", Integer.class);
	}

	private static byte[] hashOf(String joiningCode) throws Exception {
		String secret = joiningCode.substring(joiningCode.indexOf('/') + 1).replace("-", "");
		return MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.US_ASCII));
	}

	@Test
	@DisplayName("TC-007-109 | The operator invites a hospital's first facility admin")
	void operatorInvitesTheFirstAdmin() throws Exception {
		// Given a signed-in operator and a hospital.

		// When they invite Bola.
		ResultActions answer = invite(BOLA);

		// Then the answer shows the code once, good for 7 days.
		answer.andExpect(status().isCreated())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.facilityName").value("Isolo General Hospital"))
				.andExpect(jsonPath("$.email").value("bola.adeyemi@isologh.ng"));
		assertTrue(read(answer, "$.joiningCode").matches("ereach\\.local/([0-9A-HJKMNP-TV-Z]{4}-){3}[0-9A-HJKMNP-TV-Z]{4}"));
		Duration left = Duration.between(Instant.now(), Instant.parse(read(answer, "$.expiresAt")));
		assertTrue(left.compareTo(Duration.ofDays(7)) <= 0 && left.compareTo(Duration.ofDays(7).minusMinutes(5)) > 0);

		// And the saved invitation makes Bola a facility admin, on the operator's word.
		Map<String, Object> row = inside(isolo, () -> jdbcTemplate.queryForMap("SELECT array_to_string(role_codes, ',') AS roles, "
				+ "full_name, phone, department, valid_from::text, valid_to::text, created_by, accepted_at FROM invitation"));
		assertEquals("facility_admin", row.get("roles"));
		assertEquals("Bola Adeyemi", row.get("full_name"));
		assertEquals("+2348031234567", row.get("phone"));
		assertEquals("Administration", row.get("department"));
		assertEquals("2026-12-21", row.get("valid_from"));
		assertEquals("2027-12-20", row.get("valid_to"));
		assertEquals(operatorId.uuid(), row.get("created_by"));
		assertEquals(null, row.get("accepted_at"));
	}

	@Test
	@DisplayName("TC-007-110 | Only a platform operator uses this invitation")
	void onlyAnOperatorInvitesHere() throws Exception {
		// Given no session, when someone invites, then a sign-in is needed.
		mockMvc.perform(post(path(isolo)).contentType(MediaType.APPLICATION_JSON).content(BOLA).with(csrf()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

		// And given an operator whose flag is removed after signing in, the next request is refused.
		jdbcTemplate.execute("SELECT set_config('app.user_id', '" + SystemActors.INSTALLER.uuid() + "', true); "
				+ "UPDATE user_account SET is_platform_operator = false WHERE kind = 'person'");
		invite(BOLA).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
		assertEquals(0, inside(isolo, this::liveInvitations));
	}

	@Test
	@DisplayName("TC-007-111 | The hospital must exist")
	void hospitalMustExist() throws Exception {
		// Given a signed-in operator.

		// When an invitation names an unknown hospital, then it is not found.
		operator.send(path(Ids.newId()), BOLA, Ids.newId().toString())
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	@DisplayName("TC-007-112 | A new invitation replaces the unused one")
	void newInvitationReplacesTheUnusedOne() throws Exception {
		// Given an unused invitation.
		String first = read(invite(BOLA).andExpect(status().isCreated()), "$.joiningCode");

		// When the operator invites someone else.
		String second = read(invite(CHIDI).andExpect(status().isCreated()), "$.joiningCode");

		// Then only the new one is live.
		assertNotEquals(first, second);
		assertEquals("chidi.okafor@isologh.ng", inside(isolo, () -> jdbcTemplate.queryForObject(
				"SELECT email FROM invitation WHERE deleted_at IS NULL", String.class)));
	}

	@Test
	@DisplayName("TC-007-113 | The operator invites only while there is no current admin")
	void operatorInvitesOnlyWithoutACurrentAdmin() throws Exception {
		// Given a hospital with a current facility admin; the operator's own account stands in for one.
		inside(isolo, () -> {
			UUID membership = Ids.newId();
			jdbcTemplate.update("INSERT INTO facility_membership (id, facility_id, user_account_id, valid_from) "
					+ "VALUES (?, ?, ?, current_date - 30)", membership, isolo.uuid(), operatorId.uuid());
			return jdbcTemplate.update("INSERT INTO role_assignment (id, facility_id, membership_id, role_code) "
					+ "VALUES (?, ?, ?, 'facility_admin')", Ids.newId(), isolo.uuid(), membership);
		});

		// When the operator invites, then it is refused.
		invite(BOLA).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FACILITY_HAS_ADMIN"));

		// And once that membership has ended, it is accepted.
		inside(isolo, () -> jdbcTemplate.update("UPDATE facility_membership SET valid_to = current_date - 2"));
		invite(BOLA).andExpect(status().isCreated());
	}

	@Test
	@DisplayName("TC-007-114 | Wrong fields are refused together")
	void wrongFieldsAreRefusedTogether() throws Exception {
		// Given a signed-in operator and a hospital.

		// When three fields are wrong.
		invite("""
				{"fullName": " ", "email": "bola@isologh", "validFrom": "2026-12-21", "validTo": "2026-12-20"}
				""")
				// Then one problem lists all three.
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("fullName", "email", "validPeriod")));
		assertEquals(0, inside(isolo, this::liveInvitations));
	}

	@Test
	@DisplayName("TC-007-115 | The joining code is kept only as a hash")
	void joiningCodeIsKeptOnlyAsAHash(CapturedOutput output) throws Exception {
		// Given a signed-in operator and a hospital.
		String key = Ids.newId().toString();

		// When the same invitation is sent twice with one key.
		String first = read(operator.send(path(isolo), BOLA, key).andExpect(status().isCreated()), "$.joiningCode");
		String second = read(operator.send(path(isolo), BOLA, key).andExpect(status().isCreated()), "$.joiningCode");

		// Then each has its own code, and the live row holds the hash of the second.
		assertNotEquals(first, second);
		assertEquals(HexFormat.of().formatHex(hashOf(second)), inside(isolo, () -> jdbcTemplate.queryForObject(
				"SELECT encode(code_hash, 'hex') FROM invitation WHERE deleted_at IS NULL", String.class)));

		// And neither code is in a stored answer or the log. Creating the hospital left the only stored answer.
		String stored = FacilityContext.callWithContext(FacilityContext.forUserOnly(operatorId), () -> transaction.execute(_ ->
				jdbcTemplate.queryForObject("SELECT string_agg(response_body::text, ' ') FROM idempotency_record", String.class)));
		for (String code : new String[] {first, second}) {
			String shown = code.substring(code.indexOf('/') + 1);
			for (String form : new String[] {shown, shown.replace("-", "")}) {
				assertFalse(stored.contains(form));
				assertFalse(output.getAll().contains(form));
			}
		}
	}

	@Test
	@DisplayName("TC-007-116 | An invitation is seen only in its hospital or by its code")
	void invitationIsSeenOnlyInItsHospitalOrByItsCode() throws Exception {
		// Given an invitation of Isolo, and another hospital.
		String hash = HexFormat.of().formatHex(hashOf(read(invite(BOLA).andExpect(status().isCreated()), "$.joiningCode")));
		FacilityId ikorodu = hospital("Ikorodu General Hospital", "IKGH");

		// When it is read in each place, then only its hospital and the holder of its code find it.
		assertEquals(1, inside(isolo, this::liveInvitations));
		assertEquals(0, inside(ikorodu, this::liveInvitations));
		assertEquals(0, transaction.<Integer>execute(_ -> liveInvitations()).intValue());
		assertEquals(1, transaction.<Integer>execute(_ -> {
			jdbcTemplate.query("SELECT set_config('app.invitation_code_hash', ?, true)", _ -> null, hash);
			return liveInvitations();
		}).intValue());
	}
}
