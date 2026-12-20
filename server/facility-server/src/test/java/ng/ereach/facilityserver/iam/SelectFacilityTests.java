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
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ER-007, part 5: a person works in one hospital at a time (D-051). Amina Bello, the operator, also holds memberships
 * here, so one signed-in session serves both the operator's work and the hospital's.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(SelectFacilityTests.ClinicProbe.class)
class SelectFacilityTests extends PostgresIntegrationTest {

	private static final String SESSION = "/api/v1/auth/session";
	private static final String SELECT = "/api/v1/auth/select-facility";
	private static final String CLINICS = "/api/v1/test/clinics";

	/** A stand-in for the first endpoint that works inside a facility. It names no facility in its SQL conditions. */
	@RestController
	@RequestMapping(CLINICS)
	static class ClinicProbe {

		private final JdbcTemplate jdbcTemplate;
		private final TransactionTemplate transaction;

		ClinicProbe(JdbcTemplate jdbcTemplate, TransactionTemplate transaction) {
			this.jdbcTemplate = jdbcTemplate;
			this.transaction = transaction;
		}

		@GetMapping
		List<String> codes() {
			return transaction.execute(_ -> jdbcTemplate.queryForList("SELECT code FROM clinic ORDER BY code", String.class));
		}

		@PostMapping
		@ResponseStatus(HttpStatus.CREATED)
		Map<String, String> add(@RequestBody Map<String, String> clinic) {
			jdbcTemplate.update("INSERT INTO clinic (id, facility_id, code, name) VALUES (?, ?, ?, ?)", Ids.newId(),
					FacilityContext.getCurrent().facilityId().uuid(), clinic.get("code"), clinic.get("code"));
			return clinic;
		}
	}

	@Value("${spring.datasource.url}")
	String databaseUrl;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TransactionTemplate transaction;

	private OperatorSession amina;
	private UUID aminaId;
	private FacilityId isolo;
	private FacilityId ikorodu;

	@BeforeEach
	void signAminaInAndCreateTwoHospitals() throws Exception {
		amina = OperatorSession.onANewServer(mockMvc, databaseUrl);
		aminaId = jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE kind = 'person'", UUID.class);
		isolo = hospital("Isolo General Hospital", "IGH");
		ikorodu = hospital("Ikorodu General Hospital", "IKGH");
	}

	private FacilityId hospital(String name, String prefix) throws Exception {
		return FacilityId.of(JsonPath.read(amina.send("/api/v1/platform/facilities", """
				{"name": "%s", "type": "secondary", "stateCode": "LA", "lgaCode": "LA-ISL", "hospitalNumberPrefix": "%s"}
				""".formatted(name, prefix), Ids.newId().toString()).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.id"));
	}

	private void inside(FacilityId facility, String sql, Object... values) {
		FacilityContext.runWithContext(FacilityContext.forFacility(facility, SystemActors.INSTALLER),
				() -> transaction.executeWithoutResult(_ -> jdbcTemplate.update(sql, values)));
	}

	/** Makes Amina a member. The days are counted from today: 0 is today, null an open end. */
	private void join(FacilityId facility, String membershipStatus, int fromDay, Integer toDay) {
		inside(facility, "INSERT INTO facility_membership (id, facility_id, user_account_id, status, valid_from, valid_to) "
						+ "SELECT ?, ?, ?, ?, today + ?, today + ?::int FROM (SELECT (now() AT TIME ZONE 'Africa/Lagos')::date AS today) t",
				Ids.newId(), facility.uuid(), aminaId, membershipStatus, fromDay, toDay);
	}

	private void clinic(FacilityId facility, String code) {
		inside(facility, "INSERT INTO clinic (id, facility_id, code, name) VALUES (?, ?, ?, ?)",
				Ids.newId(), facility.uuid(), code, code);
	}

	/** Memberships that give no access: suspended, over, not started, and at a deactivated hospital. */
	private List<FacilityId> hospitalsWithoutAccess() throws Exception {
		FacilityId suspended = hospital("Suspended Hospital", "SUS");
		FacilityId over = hospital("Over Hospital", "OVR");
		FacilityId notStarted = hospital("Not Started Hospital", "NST");
		FacilityId closed = hospital("Closed Hospital", "CLO");
		join(suspended, "suspended", -10, null);
		join(over, "active", -10, -1);
		join(notStarted, "active", 1, null);
		join(closed, "active", -10, null);
		inside(closed, "UPDATE facility SET status = 'inactive' WHERE id = ?", closed.uuid());
		return List.of(suspended, over, notStarted, closed);
	}

	@Test
	@DisplayName("TC-007-125 | A person sees the hospitals they can work in")
	void personSeesTheHospitalsTheyCanWorkIn() throws Exception {
		// Given current memberships at two hospitals, the second starting and ending today, and four that give no access.
		join(isolo, "active", -10, null);
		join(ikorodu, "active", 0, 0);
		hospitalsWithoutAccess();

		// When the session is read, then the two are listed by name, and none is chosen.
		amina.read(SESSION).andExpect(status().isOk())
				.andExpect(jsonPath("$.facilities.length()").value(2))
				.andExpect(jsonPath("$.facilities[0].name").value("Ikorodu General Hospital"))
				.andExpect(jsonPath("$.facilities[1].name").value("Isolo General Hospital"))
				.andExpect(jsonPath("$.facilities[1].id").value(isolo.toString()))
				.andExpect(jsonPath("$.facility").doesNotExist());
	}

	@Test
	@DisplayName("TC-007-126 | Choosing a hospital replaces the session ID")
	void choosingAHospitalReplacesTheSessionId() throws Exception {
		// Given a finished sign-in and a membership at Isolo.
		join(isolo, "active", -10, null);
		Cookie before = amina.cookie();

		// When Amina chooses Isolo.
		amina.choose(isolo).andExpect(status().isOk())
				.andExpect(jsonPath("$.facility.name").value("Isolo General Hospital"));

		// Then the session has a new ID and knows the hospital, and the old ID no longer works.
		assertNotEquals(before.getValue(), amina.cookie().getValue());
		amina.read(SESSION).andExpect(jsonPath("$.facility.id").value(isolo.toString()));
		mockMvc.perform(get(SESSION).cookie(before)).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("TC-007-127 | Work happens in the chosen hospital only")
	void workHappensInTheChosenHospitalOnly() throws Exception {
		// Given memberships at both hospitals, with one clinic in each.
		join(isolo, "active", -10, null);
		join(ikorodu, "active", -10, null);
		clinic(isolo, "GOPD");
		clinic(ikorodu, "ANC");

		// When Amina works in Isolo, then they see and add only Isolo's clinics.
		amina.choose(isolo).andExpect(status().isOk());
		amina.read(CLINICS).andExpect(content().json("[\"GOPD\"]"));
		amina.sendFrom(isolo, CLINICS, "{\"code\": \"PAED\"}").andExpect(status().isCreated());
		amina.read(CLINICS).andExpect(content().json("[\"GOPD\", \"PAED\"]"));

		// And after switching, only Ikorodu's.
		amina.choose(ikorodu).andExpect(status().isOk());
		amina.read(CLINICS).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0]").value("ANC"));
	}

	@Test
	@DisplayName("TC-007-128 | A hospital the person cannot work in cannot be chosen")
	void hospitalWithoutAccessCannotBeChosen() throws Exception {
		// Given memberships that give no access, a hospital with no membership, and an unknown ID.
		List<Object> refused = new ArrayList<>(hospitalsWithoutAccess());
		refused.add(isolo);
		refused.add(Ids.newId());

		// When each is chosen, then all get the same answer, and none is chosen.
		for (Object facility : refused) {
			amina.choose(facility).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("NOT_FOUND"))
					.andExpect(jsonPath("$.detail").value("You cannot work in this facility now."));
		}
		amina.read(SESSION).andExpect(jsonPath("$.facility").doesNotExist());
	}

	@Test
	@DisplayName("TC-007-129 | A save from a tab still on another hospital is refused")
	void saveFromATabOnAnotherHospitalIsRefused() throws Exception {
		// Given a screen loaded under Isolo, and a session that has since switched to Ikorodu.
		join(isolo, "active", -10, null);
		join(ikorodu, "active", -10, null);
		amina.choose(isolo).andExpect(status().isOk());
		amina.choose(ikorodu).andExpect(status().isOk());

		// When that screen saves, and then a write names no hospital, then both are refused.
		amina.sendFrom(isolo, CLINICS, "{\"code\": \"GOPD\"}").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FACILITY_CHANGED"));
		amina.send(CLINICS, "{\"code\": \"GOPD\"}", Ids.newId().toString()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("FACILITY_CONTEXT_MISSING"));

		// And nothing was saved in either.
		amina.read(CLINICS).andExpect(jsonPath("$.length()").value(0));
		amina.choose(isolo).andExpect(status().isOk());
		amina.read(CLINICS).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	@DisplayName("TC-007-130 | Hospital work needs a chosen hospital; operator work does not")
	void hospitalWorkNeedsAChosenHospital() throws Exception {
		// Given a finished sign-in with no hospital chosen.

		// When hospital work is asked for, then a hospital must be chosen first.
		amina.read(CLINICS).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FACILITY_NOT_CHOSEN"));

		// And the operator's work goes on, without a hospital and while working in one.
		hospital("Epe General Hospital", "EPE");
		join(isolo, "active", -10, null);
		amina.choose(isolo).andExpect(status().isOk());
		hospital("Badagry General Hospital", "BGH");
	}

	@Test
	@DisplayName("TC-007-131 | A membership that ends stops the very next request")
	void membershipThatEndsStopsTheNextRequest() throws Exception {
		// Given Amina working in Isolo, also a member of Ikorodu.
		join(isolo, "active", -10, null);
		join(ikorodu, "active", -10, null);
		amina.choose(isolo).andExpect(status().isOk());
		amina.read(CLINICS).andExpect(status().isOk());

		// When the Isolo membership is suspended, then the next request is refused.
		inside(isolo, "UPDATE facility_membership SET status = 'suspended' WHERE facility_id = ?", isolo.uuid());
		amina.read(CLINICS).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FACILITY_ACCESS_ENDED"));

		// And the session offers Ikorodu, which still works.
		amina.read(SESSION).andExpect(jsonPath("$.facility").doesNotExist())
				.andExpect(jsonPath("$.facilities.length()").value(1));
		amina.choose(ikorodu).andExpect(status().isOk());
		amina.read(CLINICS).andExpect(status().isOk());
	}

	@Test
	@DisplayName("TC-007-132 | Only a finished sign-in chooses a hospital")
	void onlyAFinishedSignInChoosesAHospital() throws Exception {
		// Given a membership, no session, and a session that still needs its MFA code.
		join(isolo, "active", -10, null);
		String choice = "{\"facilityId\": \"" + isolo + "\"}";
		ResultActions password = mockMvc.perform(post("/api/v1/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\": \"amina.bello\", \"password\": \"Ikeja-General-26\"}").with(csrf()))
				.andExpect(jsonPath("$.next").value("MFA_CODE"));
		Cookie halfway = password.andReturn().getResponse().getCookie("SESSION");

		// When each chooses the hospital, then both are refused.
		mockMvc.perform(post(SELECT).contentType(MediaType.APPLICATION_JSON).content(choice).with(csrf()))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
		mockMvc.perform(post(SELECT).contentType(MediaType.APPLICATION_JSON).content(choice).with(csrf()).cookie(halfway))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

		// And the halfway session does not say where Amina works.
		mockMvc.perform(get(SESSION).cookie(halfway)).andExpect(status().isOk())
				.andExpect(jsonPath("$.facilities").isEmpty());
		assertEquals("MFA_CODE", JsonPath.read(mockMvc.perform(get(SESSION).cookie(halfway)).andReturn()
				.getResponse().getContentAsString(), "$.stage"));
	}
}
