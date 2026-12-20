package ng.ereach.facilityserver.iam;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-007, part 7: Ngozi Eze, a nurse at Isolo, joins Ikorodu on the same server through the real endpoints. */
@SpringBootTest
@AutoConfigureMockMvc
class JoinFacilityTests extends PostgresIntegrationTest {

	private static final String SESSION = "/api/v1/auth/session";
	private static final String JOIN = "/api/v1/auth/join-facility";
	private static final String PASSWORD = "Lagos-Staff-2026";
	private static final String PIN = "4821";
	private static final String NURSE = "\"roles\": [\"nurse\"], \"licence\": {\"cadre\": \"nurse\", \"licenceNumber\": \"RN-4471\"}";
	private static final String CASHIER = "\"roles\": [\"cashier\"]";
	private static final String RECORDS = "\"roles\": [\"records_officer\"]";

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
	private FacilityId ikorodu;
	private OperatorSession isoloAdmin;
	private OperatorSession ikoroduAdmin;

	@BeforeEach
	void createTwoHospitalsWithAdmins() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
		isolo = hospital("Isolo General Hospital", "IGH");
		ikorodu = hospital("Ikorodu General Hospital", "IKG");
		isoloAdmin = admin(isolo, "Bola Adeyemi", "bola");
		ikoroduAdmin = admin(ikorodu, "Kemi Lawal", "kemi");
	}

	private FacilityId hospital(String name, String prefix) throws Exception {
		return FacilityId.of(read(operator.send("/api/v1/platform/facilities", "{\"name\": \"" + name
				+ "\", \"type\": \"secondary\", \"stateCode\": \"LA\", \"lgaCode\": \"LA-ISL\", \"hospitalNumberPrefix\": \""
				+ prefix + "\"}", Ids.newId().toString()).andExpect(status().isCreated()), "$.id"));
	}

	private OperatorSession admin(FacilityId facility, String name, String username) throws Exception {
		accept(firstAdminCode(facility, name, username + "@example.ng"), username).andExpect(status().isCreated());
		OperatorSession session = OperatorSession.signIn(mockMvc, username, PASSWORD);
		session.choose(facility).andExpect(status().isOk());
		return session;
	}

	private String firstAdminCode(FacilityId facility, String name, String email) throws Exception {
		return read(operator.send("/api/v1/platform/facilities/" + facility + "/invitations",
				"{\"fullName\": \"" + name + "\", \"email\": \"" + email + "\", \"validFrom\": \"2026-01-05\"}", null)
				.andExpect(status().isCreated()), "$.joiningCode");
	}

	private String codeFrom(OperatorSession admin, FacilityId facility, String email, String extra) throws Exception {
		return read(admin.sendFrom(facility, "/api/v1/facility/invitations", "{\"fullName\": \"Ngozi Eze\", \"email\": \""
				+ email + "\", \"validFrom\": \"2026-01-05\", " + extra + "}").andExpect(status().isCreated()), "$.joiningCode");
	}

	private ResultActions accept(String code, String username) throws Exception {
		return mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON).with(csrf())
				.content("{\"joiningCode\": \"" + code + "\", \"username\": \"" + username + "\", \"password\": \"" + PASSWORD
						+ "\", \"pin\": \"" + PIN + "\"}"));
	}

	/** Ngozi has an account at Isolo, with these roles. */
	private void ngoziWorksAtIsolo(String roles) throws Exception {
		accept(codeFrom(isoloAdmin, isolo, "ngozi@example.ng", roles), "ngozi").andExpect(status().isCreated());
	}

	private OperatorSession ngoziSignsIn() throws Exception {
		return OperatorSession.signIn(mockMvc, "ngozi", PASSWORD);
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

	private <T> T inside(FacilityId facility, Supplier<T> query) {
		return FacilityContext.callWithContext(FacilityContext.forFacility(facility, SystemActors.INSTALLER),
				() -> transaction.execute(_ -> query.get()));
	}

	private int count(FacilityId facility, String sql) {
		return inside(facility, () -> jdbcTemplate.queryForObject(sql, Integer.class));
	}

	private int unusedInvitations(FacilityId facility) {
		return count(facility, "SELECT COUNT(*) FROM invitation WHERE accepted_at IS NULL AND deleted_at IS NULL");
	}

	private void expectSignedOut(Cookie cookie) throws Exception {
		mockMvc.perform(get(SESSION).cookie(cookie)).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("TC-007-142 | A person works at a second hospital with the same account")
	void personWorksAtASecondHospital() throws Exception {
		// Given Ngozi working in Isolo, invited by Ikorodu with the same licence.
		ngoziWorksAtIsolo(NURSE);
		OperatorSession ngozi = ngoziSignsIn();
		ngozi.choose(isolo).andExpect(status().isOk());
		String code = codeFrom(ikoroduAdmin, ikorodu, "ngozi@example.ng", NURSE);
		Cookie before = ngozi.cookie();

		// When they join with the code and their PIN.
		ngozi.join(code, PIN).andExpect(status().isOk())
				.andExpect(jsonPath("$.stage").value("SIGNED_IN"))
				.andExpect(jsonPath("$.facility.id").value(isolo.toString()))
				.andExpect(jsonPath("$.facilities.length()").value(2));

		// Then the session ID is new, and they can work in Ikorodu.
		expectSignedOut(before);
		ngozi.choose(ikorodu).andExpect(status().isOk());

		// And it is one account with one profile, and the code is used up.
		assertEquals(1, count(ikorodu, "SELECT COUNT(*) FROM user_account WHERE email = 'ngozi@example.ng'"));
		assertEquals(1, count(ikorodu, "SELECT COUNT(*) FROM practitioner_profile"));
		ngozi.join(code, PIN).andExpect(status().is(422)).andExpect(jsonPath("$.code").value("JOINING_CODE_INVALID"));
	}

	@Test
	@DisplayName("TC-007-143 | The third wrong PIN ends the session")
	void thirdWrongPinEndsTheSession() throws Exception {
		// Given Ngozi with a working code.
		ngoziWorksAtIsolo(CASHIER);
		OperatorSession ngozi = ngoziSignsIn();
		String code = codeFrom(ikoroduAdmin, ikorodu, "ngozi@example.ng", CASHIER);

		// When they send a wrong PIN three times.
		ngozi.join(code, "0000").andExpect(status().is(422)).andExpect(jsonPath("$.code").value("INVALID_PIN"));
		ngozi.join(code, "0000").andExpect(status().is(422)).andExpect(jsonPath("$.code").value("INVALID_PIN"));
		ngozi.join(code, "0000").andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

		// Then the session is gone, and after a full sign-in the code still works.
		expectSignedOut(ngozi.cookie());
		ngoziSignsIn().join(code, PIN).andExpect(status().isOk());
	}

	@Test
	@DisplayName("TC-007-144 | Wrong PINs sent together get no extra tries")
	void wrongPinsSentTogetherGetNoExtraTries() throws Exception {
		// Given Ngozi signed in on two PCs.
		ngoziWorksAtIsolo(CASHIER);
		String code = codeFrom(ikoroduAdmin, ikorodu, "ngozi@example.ng", CASHIER);
		OperatorSession first = ngoziSignsIn();
		OperatorSession second = ngoziSignsIn();

		// When ten wrong PINs are sent together from the first.
		List<Integer> answers = new ArrayList<>();
		try (var pool = Executors.newFixedThreadPool(10)) {
			Callable<Integer> guess = () -> first.join(code, "0000").andReturn().getResponse().getStatus();
			for (Future<Integer> answer : pool.invokeAll(Collections.nCopies(10, guess))) {
				answers.add(answer.get());
			}
		}

		// Then only two are told the PIN is wrong, and the rest must sign in.
		assertEquals(2, Collections.frequency(answers, 422), answers.toString());
		assertEquals(8, Collections.frequency(answers, 401), answers.toString());

		// And the right PIN on the second PC is refused too, until a full sign-in.
		second.join(code, PIN).andExpect(status().isUnauthorized());
		ngoziSignsIn().join(code, PIN).andExpect(status().isOk());
	}

	@Test
	@DisplayName("TC-007-145 | An invitation is for one person")
	void invitationIsForOnePerson() throws Exception {
		// Given Ngozi, and a code for Halima.
		ngoziWorksAtIsolo(CASHIER);
		OperatorSession ngozi = ngoziSignsIn();
		String halimas = codeFrom(ikoroduAdmin, ikorodu, "halima@example.ng", CASHIER);

		// When Ngozi joins with it, and then with a code that does not exist.
		ngozi.join(halimas, PIN).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INVITATION_FOR_SOMEONE_ELSE"));
		ngozi.join("ereach.local/0000-0000-0000-0000", PIN).andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("JOINING_CODE_INVALID"));

		// Then Halima can still use theirs.
		accept(halimas, "halima").andExpect(status().isCreated());
	}

	@Test
	@DisplayName("TC-007-146 | A role that needs MFA at once waits for it")
	void roleThatNeedsMfaWaitsForIt() throws Exception {
		// Given Ngozi without MFA, signed in on two PCs, and invited as a facility admin.
		ngoziWorksAtIsolo(CASHIER);
		OperatorSession ngozi = ngoziSignsIn();
		OperatorSession elsewhere = ngoziSignsIn();
		String code = codeFrom(ikoroduAdmin, ikorodu, "ngozi@example.ng", "\"roles\": [\"facility_admin\"]");

		// When they join, then they must set up MFA before anything else.
		ngozi.join(code, PIN).andExpect(status().isOk()).andExpect(jsonPath("$.stage").value("MFA_SETUP"));
		ngozi.choose(ikorodu).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
		expectSignedOut(elsewhere.cookie());

		// And afterwards they can work in Ikorodu.
		ngozi.setUpMfa();
		ngozi.choose(ikorodu).andExpect(status().isOk());
	}

	@Test
	@DisplayName("TC-007-147 | Coming back brings back no old role")
	void comingBackBringsBackNoOldRole() throws Exception {
		// Given Ngozi, whose time as a cashier at Isolo has ended, and who is invited there again.
		ngoziWorksAtIsolo(CASHIER);
		inside(isolo, () -> jdbcTemplate.update("""
				UPDATE facility_membership SET status = 'ended'
				WHERE user_account_id = (SELECT id FROM user_account WHERE username = 'ngozi')
				"""));
		String code = codeFrom(isoloAdmin, isolo, "ngozi@example.ng", RECORDS);

		// When they join.
		ngoziSignsIn().join(code, PIN).andExpect(status().isOk()).andExpect(jsonPath("$.facilities.length()").value(1));

		// Then only the new role is live, and the old one is kept as history.
		String roles = """
				SELECT string_agg(r.role_code, ',') FROM role_assignment r JOIN facility_membership m ON m.id = r.membership_id
				JOIN user_account u ON u.id = m.user_account_id WHERE u.username = 'ngozi'
				""";
		assertEquals("records_officer", inside(isolo, () -> jdbcTemplate.queryForObject(
				roles + " AND r.deleted_at IS NULL AND m.deleted_at IS NULL", String.class)));
		assertEquals("cashier", inside(isolo, () -> jdbcTemplate.queryForObject(
				roles + " AND r.deleted_at IS NOT NULL AND m.deleted_at IS NOT NULL", String.class)));
	}

	@Test
	@DisplayName("TC-007-148 | A member cannot join twice")
	void memberCannotJoinTwice() throws Exception {
		// Given an unused invitation to Ikorodu, where Ngozi has since become a member.
		ngoziWorksAtIsolo(CASHIER);
		String code = codeFrom(ikoroduAdmin, ikorodu, "ngozi@example.ng", CASHIER);
		inside(ikorodu, () -> jdbcTemplate.update("""
				INSERT INTO facility_membership (id, facility_id, user_account_id, valid_from)
				SELECT ?, ?, id, DATE '2026-01-05' FROM user_account WHERE username = 'ngozi'
				""", Ids.newId(), ikorodu.uuid()));

		// When they join, then they are told so, and the code is unused.
		ngoziSignsIn().join(code, PIN).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_MEMBER"));
		assertEquals(1, unusedInvitations(ikorodu));
	}

	@Test
	@DisplayName("TC-007-149 | An account has one licence")
	void accountHasOneLicence() throws Exception {
		// Given Ngozi, a nurse, invited by Ikorodu with another licence number.
		ngoziWorksAtIsolo(NURSE);
		String code = codeFrom(ikoroduAdmin, ikorodu, "ngozi@example.ng", NURSE.replace("RN-4471", "RN-9999"));

		// When they join, then it is refused and nothing is left behind.
		OperatorSession ngozi = ngoziSignsIn();
		ngozi.join(code, PIN).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LICENCE_DIFFERS"));
		ngozi.read(SESSION).andExpect(jsonPath("$.facilities.length()").value(1));
		assertEquals(1, unusedInvitations(ikorodu));
	}

	@Test
	@DisplayName("TC-007-150 | Only a finished sign-in joins")
	void onlyAFinishedSignInJoins() throws Exception {
		// Given no session, and a session of the operator that still needs its MFA code.
		String body = "{\"joiningCode\": \"ereach.local/0000-0000-0000-0000\", \"pin\": \"4821\"}";
		Cookie halfway = mockMvc.perform(post("/api/v1/auth/sign-in").contentType(MediaType.APPLICATION_JSON).with(csrf())
						.content("{\"username\": \"amina.bello\", \"password\": \"Ikeja-General-26\"}"))
				.andExpect(jsonPath("$.next").value("MFA_CODE")).andReturn().getResponse().getCookie("SESSION");

		// When each joins, then both are refused.
		mockMvc.perform(post(JOIN).contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
		mockMvc.perform(post(JOIN).contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()).cookie(halfway))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
	}

	@Test
	@DisplayName("TC-007-151 | The operator can be a hospital's first admin")
	void operatorCanBeAHospitalsFirstAdmin() throws Exception {
		// Given a third hospital, to which the operator invites themselves.
		FacilityId epe = hospital("Epe General Hospital", "EPE");
		String code = firstAdminCode(epe, "Amina Bello", "amina.bello@primexhospital.ng");

		// When they join with the same account, which has MFA.
		operator.join(code, PIN).andExpect(status().isOk()).andExpect(jsonPath("$.stage").value("SIGNED_IN"));

		// Then they can invite staff there, and still create hospitals.
		operator.choose(epe).andExpect(status().isOk());
		codeFrom(operator, epe, "ngozi@example.ng", CASHIER);
		hospital("Badagry General Hospital", "BGH");
	}
}
