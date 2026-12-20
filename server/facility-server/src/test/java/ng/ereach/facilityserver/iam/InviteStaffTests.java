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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.function.Supplier;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-007, part 6: Bola Adeyemi, facility admin of Isolo General Hospital, invites staff through the real endpoints. */
@SpringBootTest
@AutoConfigureMockMvc
class InviteStaffTests extends PostgresIntegrationTest {

	private static final String INVITATIONS = "/api/v1/facility/invitations";
	private static final String PASSWORD = "Isolo-Staff-2026";
	private static final String NURSE = "\"roles\": [\"nurse\"], \"licence\": {\"cadre\": \"nurse\", \"licenceNumber\": \"RN-4471\"}";
	private static final String CASHIER = "\"roles\": [\"cashier\"]";

	@Value("${spring.datasource.url}")
	String databaseUrl;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TransactionTemplate transaction;

	private OperatorSession operator;
	private OperatorSession bola;
	private FacilityId isolo;

	@BeforeEach
	void createAHospitalWithAFacilityAdmin() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
		isolo = FacilityId.of(read(operator.send("/api/v1/platform/facilities", """
				{"name": "Isolo General Hospital", "type": "secondary", "stateCode": "LA", "lgaCode": "LA-ISL",
				 "hospitalNumberPrefix": "IGH"}
				""", Ids.newId().toString()).andExpect(status().isCreated()), "$.id"));
		String code = read(operator.send("/api/v1/platform/facilities/" + isolo + "/invitations",
				person("Bola Adeyemi", "bola@isologh.ng", null), null).andExpect(status().isCreated()), "$.joiningCode");
		accept(code, "bola.adeyemi").andExpect(status().isCreated());
		bola = OperatorSession.signIn(mockMvc, "bola.adeyemi", PASSWORD);
		bola.choose(isolo).andExpect(status().isOk());
	}

	/** An invitation that started a month ago, with the extra JSON fields given. */
	private static String person(String name, String email, String extra) {
		return "{\"fullName\": \"" + name + "\", \"email\": \"" + email + "\", \"validFrom\": \"2026-01-05\""
				+ (extra == null ? "" : ", " + extra) + "}";
	}

	private ResultActions invite(OperatorSession by, String name, String email, String extra) throws Exception {
		return by.sendFrom(isolo, INVITATIONS, person(name, email, extra));
	}

	/** Bola invites someone, and gets their joining code. */
	private String codeFor(String name, String email, String extra) throws Exception {
		return read(invite(bola, name, email, extra).andExpect(status().isCreated()), "$.joiningCode");
	}

	private ResultActions accept(String code, String username) throws Exception {
		return mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON).with(csrf())
				.content("{\"joiningCode\": \"" + code + "\", \"username\": \"" + username + "\", \"password\": \"" + PASSWORD
						+ "\", \"pin\": \"4821\"}"));
	}

	private ResultActions signIn(String username) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/sign-in").contentType(MediaType.APPLICATION_JSON).with(csrf())
				.content("{\"username\": \"" + username + "\", \"password\": \"" + PASSWORD + "\"}"));
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

	private <T> T insideIsolo(Supplier<T> query) {
		return FacilityContext.callWithContext(FacilityContext.forFacility(isolo, SystemActors.INSTALLER),
				() -> transaction.execute(_ -> query.get()));
	}

	private int unusedInvitations() {
		return insideIsolo(() -> jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM invitation WHERE accepted_at IS NULL AND deleted_at IS NULL", Integer.class));
	}

	@Test
	@DisplayName("TC-007-134 | A facility admin invites a clinician")
	void facilityAdminInvitesAClinician() throws Exception {
		// Given Bola, working in Isolo.

		// When they invite a nurse, who accepts.
		String code = codeFor("Ngozi Eze", "ngozi@isologh.ng", "\"department\": \"Triage\", \"roles\": [\"nurse\"], "
				+ "\"licence\": {\"cadre\": \"nurse\", \"licenceNumber\": \" RN-4471 \", \"specialty\": \"Paediatrics\"}");
		accept(code, "ngozi.eze").andExpect(status().isCreated());

		// Then Ngozi is a nurse at Isolo with their licence on record, and has 30 days to set up MFA.
		Map<String, Object> row = insideIsolo(() -> jdbcTemplate.queryForMap("""
				SELECT m.department, r.role_code, p.cadre, p.licence_body, p.licence_number, p.specialty,
				       u.mfa_required_by = i.accepted_at + interval '720 hours' AS mfa_in_30_days
				FROM user_account u JOIN facility_membership m ON m.user_account_id = u.id
				JOIN role_assignment r ON r.membership_id = m.id JOIN practitioner_profile p ON p.user_account_id = u.id
				JOIN invitation i ON i.accepted_by = u.id
				WHERE u.username = 'ngozi.eze'
				"""));
		assertEquals(Map.of("department", "Triage", "role_code", "nurse", "cadre", "nurse", "licence_body", "NMCN",
				"licence_number", "RN-4471", "specialty", "Paediatrics", "mfa_in_30_days", true), row);
		signIn("ngozi.eze").andExpect(status().isOk()).andExpect(jsonPath("$.next").value("SIGNED_IN"));
	}

	@Test
	@DisplayName("TC-007-135 | Only a facility admin invites staff")
	void onlyAFacilityAdminInvitesStaff() throws Exception {
		// Given a records officer working in Isolo.
		accept(codeFor("Tunde Alabi", "tunde@isologh.ng", "\"roles\": [\"records_officer\"]"), "tunde.alabi")
				.andExpect(status().isCreated());
		OperatorSession tunde = OperatorSession.signIn(mockMvc, "tunde.alabi", PASSWORD);
		tunde.choose(isolo).andExpect(status().isOk());

		// When nobody, the operator and the records officer invite, then each is refused in its own way.
		mockMvc.perform(post(INVITATIONS).contentType(MediaType.APPLICATION_JSON).with(csrf())
						.content(person("Chidi Okafor", "chidi@isologh.ng", CASHIER)))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
		invite(operator, "Chidi Okafor", "chidi@isologh.ng", CASHIER)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FACILITY_NOT_CHOSEN"));
		invite(tunde, "Chidi Okafor", "chidi@isologh.ng", CASHIER)
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
		assertEquals(0, unusedInvitations());
	}

	@Test
	@DisplayName("TC-007-136 | A removed role stops the very next request")
	void removedRoleStopsTheNextRequest() throws Exception {
		// Given Bola, who has just invited someone.
		codeFor("Chidi Okafor", "chidi@isologh.ng", CASHIER);

		// When their role is removed, then the next invitation in the same session is refused.
		insideIsolo(() -> jdbcTemplate.update("UPDATE role_assignment SET deleted_at = now()"));
		invite(bola, "Ngozi Eze", "ngozi@isologh.ng", NURSE)
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
	}

	@Test
	@DisplayName("TC-007-137 | The licence must fit the roles")
	void licenceMustFitTheRoles() throws Exception {
		// Given Bola, working in Isolo.
		String doctorsLicence = "\"licence\": {\"cadre\": \"doctor\", \"licenceNumber\": \"MDCN-1\"}";
		Map<String, String> wrongFieldByRequest = Map.of(
				"\"roles\": [\"doctor\"]", "licenceForRoles",
				"\"roles\": [\"nurse\"], " + doctorsLicence, "licenceForRoles",
				"\"roles\": [\"cashier\"], " + doctorsLicence, "licenceForRoles",
				"\"roles\": []", "roles",
				"\"roles\": [\"platform_operator\"]", "knownRoles");

		// When each is sent, then it is refused and the field is named.
		for (Map.Entry<String, String> wrong : wrongFieldByRequest.entrySet()) {
			invite(bola, "Chidi Okafor", "chidi@isologh.ng", wrong.getKey()).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
					.andExpect(jsonPath("$.errors[*].field", hasItem(wrong.getValue())));
		}
		assertEquals(0, unusedInvitations());
	}

	@Test
	@DisplayName("TC-007-138 | Inviting a person again replaces only their own invitation")
	void invitingAgainReplacesOnlyTheirOwn() throws Exception {
		// Given unused invitations of Chidi and Ngozi.
		String chidi = codeFor("Chidi Okafor", "chidi@isologh.ng", CASHIER);
		String ngoziFirst = codeFor("Ngozi Eze", "ngozi@isologh.ng", NURSE);

		// When Ngozi is invited again, with capitals in the email.
		String ngoziSecond = codeFor("Ngozi Eze", "Ngozi@isologh.ng", NURSE);

		// Then only Ngozi's first code stops working.
		accept(ngoziFirst, "ngozi.eze").andExpect(status().is(422)).andExpect(jsonPath("$.code").value("JOINING_CODE_INVALID"));
		accept(ngoziSecond, "ngozi.eze").andExpect(status().isCreated());
		accept(chidi, "chidi.okafor").andExpect(status().isCreated());
	}

	@Test
	@DisplayName("TC-007-139 | A member, or a licence of someone else, is refused")
	void memberOrLicenceOfSomeoneElseIsRefused() throws Exception {
		// Given Ngozi, a nurse at Isolo.
		accept(codeFor("Ngozi Eze", "ngozi@isologh.ng", NURSE), "ngozi.eze").andExpect(status().isCreated());

		// When Ngozi is invited again, and then someone else with Ngozi's licence, then each has its own answer.
		invite(bola, "Ngozi Eze", "ngozi@isologh.ng", NURSE)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_MEMBER"));
		invite(bola, "Halima Musa", "halima@isologh.ng", NURSE)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LICENCE_TAKEN"));
		assertEquals(0, unusedInvitations());
	}

	@Test
	@DisplayName("TC-007-140 | Two invitations with one licence make one account")
	void twoInvitationsWithOneLicenceMakeOneAccount() throws Exception {
		// Given two unused invitations that name the same licence.
		String ngozi = codeFor("Ngozi Eze", "ngozi@isologh.ng", NURSE);
		String halima = codeFor("Halima Musa", "halima@isologh.ng", NURSE);

		// When both are accepted, then the second is refused.
		accept(ngozi, "ngozi.eze").andExpect(status().isCreated());
		accept(halima, "halima.musa").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LICENCE_TAKEN"));

		// And it left nothing behind.
		assertEquals(0, jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM user_account WHERE username = 'halima.musa'", Integer.class).intValue());
		assertEquals(1, unusedInvitations());
	}

	@Test
	@DisplayName("TC-007-141 | A person can hold several roles")
	void personCanHoldSeveralRoles() throws Exception {
		// Given Bola, working in Isolo.

		// When they invite Chidi with two roles, one of them elevated.
		accept(codeFor("Chidi Okafor", "chidi@isologh.ng", "\"roles\": [\"cashier\", \"data_protection_lead\"]"), "chidi.okafor")
				.andExpect(status().isCreated());

		// Then Chidi holds both, and must set up MFA at once.
		assertEquals("cashier,data_protection_lead", insideIsolo(() -> jdbcTemplate.queryForObject("""
				SELECT string_agg(r.role_code, ',' ORDER BY r.role_code) FROM role_assignment r
				JOIN facility_membership m ON m.id = r.membership_id JOIN user_account u ON u.id = m.user_account_id
				WHERE u.username = 'chidi.okafor'
				""", String.class)));
		signIn("chidi.okafor").andExpect(status().isOk()).andExpect(jsonPath("$.next").value("MFA_SETUP"));
	}
}
