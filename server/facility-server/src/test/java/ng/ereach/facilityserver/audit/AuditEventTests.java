package ng.ereach.facilityserver.audit;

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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-009, part 1: what Bola Adeyemi, the admin at Isolo, and the people around them leave in the audit trail. */
@SpringBootTest
@AutoConfigureMockMvc
class AuditEventTests extends PostgresIntegrationTest {

	private static final String FACILITIES = "/api/v1/platform/facilities";
	private static final String FIRST_ADMIN = "/api/v1/platform/facilities/{facilityId}/invitations";
	private static final String STAFF = "/api/v1/facility/invitations";
	private static final String CLINICS = "/api/v1/facility/clinics";
	private static final String ACCEPT = "/api/v1/invitations/accept";
	private static final String SIGN_IN = "/api/v1/auth/sign-in";
	private static final String MFA = "/api/v1/auth/mfa";
	private static final String PASSWORD = "Lagos-Staff-2026";
	private static final String PIN = "4821";

	/** Every endpoint that writes, and the event it leaves. Adding one without an event here fails TC-009-01. */
	private static final Map<String, String> WRITING_ENDPOINTS = Map.ofEntries(
			Map.entry("/api/v1/setup/platform-operator", "platform_operator.create"),
			Map.entry(SIGN_IN, "session.sign_in"),
			Map.entry("/api/v1/auth/sign-in/mfa", "session.sign_in"),
			Map.entry(MFA, "session.sign_in"),
			Map.entry("/api/v1/auth/mfa/setup", "mfa.setup_start"),
			Map.entry("/api/v1/auth/mfa/confirm", "mfa.confirm"),
			Map.entry("/api/v1/auth/select-facility", "session.choose_facility"),
			Map.entry("/api/v1/auth/join-facility", "invitation.accept"),
			Map.entry("/api/v1/auth/sign-out", "session.sign_out"),
			Map.entry(ACCEPT, "invitation.accept"),
			Map.entry(FACILITIES, "facility.create"),
			Map.entry(FIRST_ADMIN, "facility.invite_first_admin"),
			Map.entry(STAFF, "invitation.create"),
			Map.entry(CLINICS, "clinic.create"));

	@Value("${spring.datasource.url}")
	String databaseUrl;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	AuditWriter auditWriter;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping endpoints;

	private final List<FacilityId> hospitals = new ArrayList<>();
	private OperatorSession operator;
	private FacilityId isolo;
	private FacilityId ikorodu;
	private OperatorSession bola;
	private OperatorSession kemi;

	@BeforeEach
	void createTwoHospitalsWithAdmins() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
		isolo = hospital("Isolo General Hospital", "IGH");
		ikorodu = hospital("Ikorodu General Hospital", "IKG");
		bola = admin(isolo, "Bola Adeyemi", "bola");
		kemi = admin(ikorodu, "Kemi Lawal", "kemi");
	}

	@Test
	@DisplayName("TC-009-01 | Every endpoint that writes leaves an event")
	void everyWritingEndpointLeavesAnEvent() throws Exception {
		// Given every writing endpoint of the server, three of which were already used to set it up.
		TreeSet<String> writing = new TreeSet<>();
		endpoints.getHandlerMethods().forEach((mapping, method) -> {
			if (method.getBeanType().getName().startsWith("ng.ereach.")
					&& !mapping.getMethodsCondition().getMethods().equals(Set.of(RequestMethod.GET))) {
				writing.addAll(mapping.getPatternValues());
			}
		});
		assertEquals(new TreeSet<>(WRITING_ENDPOINTS.keySet()), writing);
		TreeSet<String> used = new TreeSet<>();
		for (String path : List.of("/api/v1/setup/platform-operator", "/api/v1/auth/mfa/setup", "/api/v1/auth/mfa/confirm")) {
			assertTrue(actions(allEvents()).contains(WRITING_ENDPOINTS.get(path)), path);
			used.add(path);
		}

		// When each of the others is used.
		String epe = read(leaves(used, FACILITIES, () -> operator.send(FACILITIES, hospitalJson("Epe General Hospital", "EGH"), key())), "$.id");
		hospitals.add(FacilityId.of(epe));
		leaves(used, FIRST_ADMIN, () -> operator.send(FIRST_ADMIN.replace("{facilityId}", epe), adminJson("Tunde Ojo", "tunde@example.ng"), null));
		String first = read(leaves(used, STAFF, () -> bola.sendFrom(isolo, STAFF, nurseJson())), "$.joiningCode");
		leaves(used, ACCEPT, () -> accept(first, "ngozi"));
		leaves(used, CLINICS, () -> bola.sendFrom(isolo, CLINICS, clinicJson("GOPD")));
		leaves(used, SIGN_IN, () -> signIn("ngozi", PASSWORD));
		OperatorSession ngozi = OperatorSession.signIn(mockMvc, "ngozi", PASSWORD);
		leaves(used, "/api/v1/auth/select-facility", () -> ngozi.choose(isolo));
		String second = read(kemi.sendFrom(ikorodu, STAFF, nurseJson()), "$.joiningCode");
		leaves(used, "/api/v1/auth/join-facility", () -> ngozi.join(second, PIN));
		leaves(used, "/api/v1/auth/sign-in/mfa", () -> anonymous("/api/v1/auth/sign-in/mfa", "{\"username\": \"bola\", \"password\": \""
				+ PASSWORD + "\", \"method\": \"totp\", \"code\": \"" + bola.nextCode() + "\"}"));
		Cookie waiting = sessionOf(signIn("kemi", PASSWORD));
		leaves(used, MFA, () -> sendCode(waiting, kemi.nextCode()));
		leaves(used, "/api/v1/auth/sign-out", () -> bola.send("/api/v1/auth/sign-out", "{}", null));

		// Then none was left out.
		assertEquals(writing, used);
	}

	@Test
	@DisplayName("TC-009-02 | The events of one sign-in carry one ID, which is not the session's")
	void oneSignInHasOneId() throws Exception {
		// Given Bola, who signed in and chose Isolo.
		UUID signInId = (UUID) last(isolo, "session.choose_facility").get("sign_in_id");
		assertNotNull(signInId);

		// When Bola adds a clinic.
		bola.sendFrom(isolo, CLINICS, clinicJson("GOPD")).andExpect(status().isCreated());

		// Then that event and the sign-in carry the same ID.
		assertEquals(signInId, last(isolo, "clinic.create").get("sign_in_id"));
		assertTrue(events(null).stream().anyMatch(event -> event.get("action").equals("session.sign_in")
				&& signInId.equals(event.get("sign_in_id"))));

		// And it would not open Bola's session.
		assertNotEquals(new String(Base64.getDecoder().decode(bola.cookie().getValue())), signInId.toString());
	}

	@Test
	@DisplayName("TC-009-03 | An event says who, where, what and which policy allowed it")
	void anEventSaysWhoWhereAndWhy() throws Exception {
		// Given Bola at Isolo.
		// When Bola adds a clinic.
		String clinicId = read(bola.sendFrom(isolo, CLINICS, clinicJson("GOPD")).andExpect(status().isCreated()), "$.id");

		// Then the event names Bola, their role, the clinic, the policy and the PC.
		Map<String, Object> event = only(isolo, "clinic.create");
		assertEquals(accountId("bola"), event.get("actor_user_id"));
		assertEquals("facility_admin", event.get("roles"));
		assertEquals(clinicId, event.get("resource_id").toString());
		assertEquals("allow", event.get("decision"));
		assertEquals("clinic-create-by-facility-admin", event.get("policies"));
		assertEquals("127.0.0.1", event.get("client_ip"));

		// And the policies it was decided under are kept.
		assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM policy_set WHERE version = ?", Integer.class,
				event.get("policy_version")));
	}

	@Test
	@DisplayName("TC-009-04 | A failed sign-in names the account only when there is one")
	void aFailedSignInIsRecorded() throws Exception {
		// Given Bola's account, and a username nobody has.
		// When each is tried with a wrong password.
		signIn("bola", "Wrong-Password-1").andExpect(status().isUnauthorized());
		signIn("nobody.here", "Wrong-Password-1").andExpect(status().isUnauthorized());

		// Then both events are by the sign-in actor, and only the first names an account.
		List<Map<String, Object>> failures = events(null).stream()
				.filter(event -> event.get("action").equals("session.sign_in_failed")).toList();
		assertEquals(2, failures.size());
		assertEquals(accountId("bola"), failures.get(0).get("resource_id"));
		assertNull(failures.get(1).get("resource_id"));
		for (Map<String, Object> failure : failures) {
			assertEquals(SystemActors.SIGN_IN.uuid(), failure.get("actor_user_id"));
			assertEquals("deny", failure.get("decision"));
		}
	}

	@Test
	@DisplayName("TC-009-05 | An accepted password is recorded even when the code never comes")
	void anAcceptedPasswordIsRecorded() throws Exception {
		// Given Bola, who has an authenticator app.
		int before = count(null, "session.password_accepted");

		// When somebody types Bola's password and stops at the code.
		signIn("bola", PASSWORD).andExpect(status().isOk());

		// Then that is the newest event, and no sign-in follows it.
		assertEquals(before + 1, count(null, "session.password_accepted"));
		assertEquals("session.password_accepted", events(null).getLast().get("action"));
	}

	@Test
	@DisplayName("TC-009-06 | Every refusal of a signed-in person leaves one event")
	void everyRefusalLeavesOneEvent() throws Exception {
		// Given Ngozi, a nurse at Isolo.
		OperatorSession ngozi = ngoziJoinsIsolo();

		// When Ngozi chooses a hospital where they do not work, adds a clinic, and comes back after their membership ended.
		ngozi.choose(ikorodu).andExpect(status().isNotFound());
		ngozi.choose(isolo).andExpect(status().isOk());
		ngozi.sendFrom(isolo, CLINICS, clinicJson("ANC")).andExpect(status().isForbidden());
		inside(isolo, () -> jdbcTemplate.update("UPDATE facility_membership SET status = 'ended' WHERE user_account_id = ?",
				accountId("ngozi")));
		ngozi.read(CLINICS).andExpect(status().isForbidden());

		// Then each refusal is one event, with the reason.
		Map<String, Object> choice = only(null, "session.choose_facility");
		assertEquals("deny", choice.get("decision"));
		assertEquals(ikorodu.uuid(), choice.get("resource_id"));
		Map<String, Object> clinic = only(isolo, "clinic.create");
		assertEquals("deny", clinic.get("decision"));
		assertEquals("nurse", clinic.get("roles"));
		assertEquals("{\"reason\": \"ACCESS_DENIED\"}", clinic.get("details"));
		assertNotNull(clinic.get("policy_version"));
		assertEquals("{\"reason\": \"FACILITY_ACCESS_ENDED\"}", only(null, "facility.use").get("details"));
	}

	@Test
	@DisplayName("TC-009-07 | A change that fails leaves no event")
	void aFailedChangeLeavesNoEvent() throws Exception {
		// Given a clinic GOPD at Isolo.
		bola.sendFrom(isolo, CLINICS, clinicJson("GOPD")).andExpect(status().isCreated());

		// When Bola adds GOPD again, and a transaction that has written an event rolls back.
		bola.sendFrom(isolo, CLINICS, clinicJson("GOPD")).andExpect(status().isConflict());
		FacilityContext.runWithContext(FacilityContext.forFacility(isolo, SystemActors.INSTALLER),
				() -> transaction.executeWithoutResult(work -> {
					auditWriter.record(AuditEvent.done("clinic.create", "clinic", null));
					work.setRollbackOnly();
				}));

		// Then only the first clinic left an event.
		assertEquals(1, count(isolo, "clinic.create"));
	}

	@Test
	@DisplayName("TC-009-08 | A repeated request leaves no second event")
	void aRepeatLeavesNoSecondEvent() throws Exception {
		// Given a hospital created with a key.
		String key = key();
		String json = hospitalJson("Epe General Hospital", "EGH");
		operator.send(FACILITIES, json, key).andExpect(status().isCreated());
		int before = count(null, "facility.create");

		// When the same request is sent again.
		operator.send(FACILITIES, json, key).andExpect(status().isCreated());

		// Then nothing new is recorded.
		assertEquals(3, before);
		assertEquals(before, count(null, "facility.create"));
	}

	@Test
	@DisplayName("TC-009-09 | The application cannot change or delete an event")
	void eventsCannotBeChanged() {
		// Given the events so far, and the application's own database user.
		// When it tries to change or delete them, or the stored policies.
		// Then the database refuses each time.
		for (String sql : List.of("UPDATE audit_event SET action = 'nothing'", "DELETE FROM audit_event",
				"UPDATE policy_set SET definition = '{}'", "DELETE FROM policy_set")) {
			DataAccessException refused = assertThrows(DataAccessException.class, () -> jdbcTemplate.update(sql));
			assertTrue(refused.getMostSpecificCause().getMessage().contains("permission denied"), refused.getMessage());
		}
	}

	@Test
	@DisplayName("TC-009-10 | One hospital cannot read another's events, and nobody writes in another name")
	void hospitalsAreKeptApart() throws Exception {
		// Given a clinic added at Isolo.
		bola.sendFrom(isolo, CLINICS, clinicJson("GOPD")).andExpect(status().isCreated());
		assertEquals(1, count(isolo, "clinic.create"));

		// When Ikorodu, and work outside any hospital, look for it.
		// Then they find nothing.
		assertEquals(0, count(ikorodu, "clinic.create"));
		assertEquals(0, count(null, "clinic.create"));

		// And Ikorodu cannot add an event to Isolo, or in Bola's name.
		String insert = "INSERT INTO audit_event (id, facility_id, actor_user_id, action, resource_type, decision) "
				+ "VALUES (?, ?, ?, 'x', 'x', 'allow')";
		for (Object[] values : List.of(new Object[]{Ids.newId(), isolo.uuid(), SystemActors.INSTALLER.uuid()},
				new Object[]{Ids.newId(), ikorodu.uuid(), accountId("bola")})) {
			DataAccessException refused = assertThrows(DataAccessException.class,
					() -> inside(ikorodu, () -> jdbcTemplate.update(insert, values)));
			assertTrue(refused.getMostSpecificCause().getMessage().contains("row-level security"), refused.getMessage());
		}
	}

	@Test
	@DisplayName("TC-009-11 | No secret, email or typed username reaches the trail")
	void noSecretReachesTheTrail() throws Exception {
		// Given Ngozi, who joined Isolo and has a code for Ikorodu.
		OperatorSession ngozi = ngoziJoinsIsolo();
		String joiningCode = read(kemi.sendFrom(ikorodu, STAFF, nurseJson()), "$.joiningCode");

		// When Ngozi types a wrong PIN, somebody types their password as the username, and a phone code is wrong.
		ngozi.join(joiningCode, "9753");
		signIn("My-Secret-Password-9", "Wrong-Password-1").andExpect(status().isUnauthorized());
		String code = bola.nextCode();
		String wrongCode = (code.startsWith("0") ? "1" : "0") + code.substring(1);
		sendCode(sessionOf(signIn("bola", PASSWORD)), wrongCode).andExpect(status().isUnauthorized());

		// Then each left an event, and nothing that was typed is in any of them.
		assertEquals(1, count(null, "session.pin_failed"));
		assertEquals(2, count(null, "session.sign_in_failed"));
		for (Map<String, Object> event : allEvents()) {
			String text = event.get("action") + " " + event.get("resource_type") + " " + event.get("roles") + " " + event.get("details");
			for (String typed : List.of(PASSWORD, "Ikeja-General-26", "Wrong-Password-1", "My-Secret-Password-9", PIN, "9753", wrongCode,
					"@", "ngozi", "Ngozi", joiningCode.substring(joiningCode.indexOf('/') + 1))) {
				assertFalse(text.contains(typed), text);
			}
		}
	}

	private interface Call {
		ResultActions make() throws Exception;
	}

	/** Makes the call, which must succeed, and finds the endpoint's event among the new ones. */
	private ResultActions leaves(Set<String> used, String path, Call call) throws Exception {
		int before = allEvents().size();
		ResultActions answer = call.make();
		int status = answer.andReturn().getResponse().getStatus();
		assertTrue(status >= 200 && status < 300,
				path + " answered " + status + ": " + answer.andReturn().getResponse().getContentAsString());
		List<String> added = actions(allEvents().stream().skip(before).filter(event -> event.get("decision").equals("allow")).toList());
		assertTrue(added.contains(WRITING_ENDPOINTS.get(path)), path + " left " + added);
		used.add(path);
		return answer;
	}

	/** The events of one hospital, or of none, oldest first. */
	private List<Map<String, Object>> events(FacilityId facility) {
		String sql = """
				SELECT seq, actor_user_id, array_to_string(actor_roles, ',') AS roles, sign_in_id, action, resource_type,
				       resource_id, decision, array_to_string(policy_ids, ',') AS policies, policy_version,
				       host(client_ip) AS client_ip, details::text AS details
				FROM audit_event ORDER BY seq
				""";
		return facility == null ? jdbcTemplate.queryForList(sql) : inside(facility, () -> jdbcTemplate.queryForList(sql));
	}

	private List<Map<String, Object>> allEvents() {
		List<Map<String, Object>> all = new ArrayList<>(events(null));
		hospitals.forEach(hospital -> all.addAll(events(hospital)));
		all.sort((left, right) -> Long.compare((long) left.get("seq"), (long) right.get("seq")));
		return all;
	}

	private static List<String> actions(List<Map<String, Object>> events) {
		return events.stream().map(event -> (String) event.get("action")).toList();
	}

	private int count(FacilityId facility, String action) {
		return (int) actions(events(facility)).stream().filter(action::equals).count();
	}

	private Map<String, Object> last(FacilityId facility, String action) {
		return events(facility).stream().filter(event -> event.get("action").equals(action)).toList().getLast();
	}

	private Map<String, Object> only(FacilityId facility, String action) {
		assertEquals(1, count(facility, action), action);
		return last(facility, action);
	}

	private UUID accountId(String username) {
		return jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE username = ?", UUID.class, username);
	}

	private <T> T inside(FacilityId facility, Supplier<T> work) {
		return FacilityContext.callWithContext(FacilityContext.forFacility(facility, SystemActors.INSTALLER),
				() -> transaction.execute(_ -> work.get()));
	}

	private FacilityId hospital(String name, String prefix) throws Exception {
		FacilityId hospital = FacilityId.of(read(operator.send(FACILITIES, hospitalJson(name, prefix), key())
				.andExpect(status().isCreated()), "$.id"));
		hospitals.add(hospital);
		return hospital;
	}

	private OperatorSession admin(FacilityId facility, String name, String username) throws Exception {
		String code = read(operator.send(FIRST_ADMIN.replace("{facilityId}", facility.toString()),
				adminJson(name, username + "@example.ng"), null).andExpect(status().isCreated()), "$.joiningCode");
		accept(code, username).andExpect(status().isCreated());
		OperatorSession session = OperatorSession.signIn(mockMvc, username, PASSWORD);
		session.choose(facility).andExpect(status().isOk());
		return session;
	}

	private OperatorSession ngoziJoinsIsolo() throws Exception {
		accept(read(bola.sendFrom(isolo, STAFF, nurseJson()).andExpect(status().isCreated()), "$.joiningCode"), "ngozi")
				.andExpect(status().isCreated());
		return OperatorSession.signIn(mockMvc, "ngozi", PASSWORD);
	}

	private ResultActions accept(String code, String username) throws Exception {
		return anonymous(ACCEPT, "{\"joiningCode\": \"" + code + "\", \"username\": \"" + username + "\", \"password\": \""
				+ PASSWORD + "\", \"pin\": \"" + PIN + "\"}");
	}

	private ResultActions signIn(String username, String password) throws Exception {
		return anonymous(SIGN_IN, "{\"username\": \"" + username + "\", \"password\": \"" + password + "\"}");
	}

	private ResultActions anonymous(String path, String json) throws Exception {
		return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).with(csrf()).content(json));
	}

	private ResultActions sendCode(Cookie session, String code) throws Exception {
		return mockMvc.perform(post(MFA).contentType(MediaType.APPLICATION_JSON).cookie(session).with(csrf())
				.content("{\"method\": \"totp\", \"code\": \"" + code + "\"}"));
	}

	private static Cookie sessionOf(ResultActions answer) {
		return answer.andReturn().getResponse().getCookie("SESSION");
	}

	private static String hospitalJson(String name, String prefix) {
		return "{\"name\": \"" + name + "\", \"type\": \"secondary\", \"stateCode\": \"LA\", \"lgaCode\": \"LA-ISL\", "
				+ "\"hospitalNumberPrefix\": \"" + prefix + "\"}";
	}

	private static String adminJson(String name, String email) {
		return "{\"fullName\": \"" + name + "\", \"email\": \"" + email + "\", \"validFrom\": \"2026-01-05\"}";
	}

	private static String nurseJson() {
		return "{\"fullName\": \"Ngozi Eze\", \"email\": \"ngozi@example.ng\", \"validFrom\": \"2026-01-05\", \"roles\": [\"nurse\"], "
				+ "\"licence\": {\"cadre\": \"nurse\", \"licenceNumber\": \"RN-4471\"}}";
	}

	private static String clinicJson(String code) {
		return "{\"code\": \"" + code + "\", \"name\": \"" + code + " clinic\"}";
	}

	private static String key() {
		return Ids.newId().toString();
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}
}
