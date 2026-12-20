package ng.ereach.facilityserver.platform;

import com.jayway.jsonpath.JsonPath;
import ng.ereach.facilityserver.OperatorSession;
import ng.ereach.facilityserver.PostgresIntegrationTest;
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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-006, part 6: facility admins add the clinics of Isolo and Ikorodu through the real endpoints. */
@SpringBootTest
@AutoConfigureMockMvc
class ClinicTests extends PostgresIntegrationTest {

	private static final String CLINICS = "/api/v1/facility/clinics";
	private static final String PASSWORD = "Lagos-Staff-2026";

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
	private OperatorSession bola;

	@BeforeEach
	void createAHospitalWithAFacilityAdmin() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
		isolo = hospital("Isolo General Hospital", "IGH");
		bola = admin(isolo, "bola");
	}

	private FacilityId hospital(String name, String prefix) throws Exception {
		return FacilityId.of(read(operator.send("/api/v1/platform/facilities", "{\"name\": \"" + name
				+ "\", \"type\": \"secondary\", \"stateCode\": \"LA\", \"lgaCode\": \"LA-ISL\", \"hospitalNumberPrefix\": \""
				+ prefix + "\"}", Ids.newId().toString()).andExpect(status().isCreated()), "$.id"));
	}

	private OperatorSession admin(FacilityId facility, String username) throws Exception {
		return join(facility, username, read(operator.send("/api/v1/platform/facilities/" + facility + "/invitations",
				person(username, ""), null).andExpect(status().isCreated()), "$.joiningCode"));
	}

	private static String person(String username, String extra) {
		return "{\"fullName\": \"" + username + "\", \"email\": \"" + username
				+ "@example.ng\", \"validFrom\": \"2026-01-05\"" + extra + "}";
	}

	/** Makes the account, signs in and chooses the facility. */
	private OperatorSession join(FacilityId facility, String username, String code) throws Exception {
		mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON).with(csrf())
				.content("{\"joiningCode\": \"" + code + "\", \"username\": \"" + username + "\", \"password\": \""
						+ PASSWORD + "\", \"pin\": \"4821\"}")).andExpect(status().isCreated());
		OperatorSession session = OperatorSession.signIn(mockMvc, username, PASSWORD);
		session.choose(facility).andExpect(status().isOk());
		return session;
	}

	private static String clinic(String code, String name) {
		return "{\"code\": \"" + code + "\", \"name\": \"" + name + "\"}";
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

	private int clinicsAtIsolo() {
		return FacilityContext.callWithContext(FacilityContext.forFacility(isolo, SystemActors.INSTALLER),
				() -> transaction.<Integer>execute(_ -> jdbcTemplate.queryForObject("SELECT COUNT(*) FROM clinic", Integer.class)));
	}

	@Test
	@DisplayName("TC-006-69 | A facility admin adds clinics, and they are listed by name")
	void facilityAdminAddsClinics() throws Exception {
		// Given Bola, facility admin of Isolo, which has no clinic.
		bola.read(CLINICS).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());

		// When they add two.
		bola.sendFrom(isolo, CLINICS, clinic("PAED", " Paediatrics ")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.code").value("PAED"))
				.andExpect(jsonPath("$.name").value("Paediatrics"))
				.andExpect(jsonPath("$.status").value("active"));
		bola.sendFrom(isolo, CLINICS, clinic("GOPD", "General Outpatient")).andExpect(status().isCreated());

		// Then both are listed by name, in the shape of every list.
		bola.read(CLINICS).andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].code", contains("GOPD", "PAED")))
				.andExpect(jsonPath("$.nextCursor").isEmpty());
	}

	@Test
	@DisplayName("TC-006-70 | Wrong clinic fields are refused together")
	void wrongFieldsAreRefusedTogether() throws Exception {
		// Given Bola, working in Isolo.

		// When a lower-case code with a blank name, and a name that is too long, are sent.
		bola.sendFrom(isolo, CLINICS, clinic("gopd", " ")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("code", "name")));
		bola.sendFrom(isolo, CLINICS, clinic("GOPD", "x".repeat(256))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[*].field", contains("name")));

		// Then nothing is saved.
		assertEquals(0, clinicsAtIsolo());
	}

	@Test
	@DisplayName("TC-006-71 | A clinic code is used once in a hospital, even at the same moment")
	void clinicCodeIsUsedOnce() throws Exception {
		// Given Bola, working in Isolo.

		// When five requests for GOPD are sent together.
		List<Integer> answers = new ArrayList<>();
		try (var pool = Executors.newFixedThreadPool(5)) {
			Callable<Integer> add = () -> bola.sendFrom(isolo, CLINICS, clinic("GOPD", "General Outpatient"))
					.andReturn().getResponse().getStatus();
			for (Future<Integer> answer : pool.invokeAll(Collections.nCopies(5, add))) {
				answers.add(answer.get());
			}
		}

		// Then one is made, and the others, like a later one, are told the code is taken.
		assertEquals(1, Collections.frequency(answers, 201), answers.toString());
		assertEquals(4, Collections.frequency(answers, 409), answers.toString());
		bola.sendFrom(isolo, CLINICS, clinic("GOPD", "Another")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLINIC_CODE_TAKEN"));
		assertEquals(1, clinicsAtIsolo());
	}

	@Test
	@DisplayName("TC-006-72 | Two hospitals each have their own GOPD")
	void twoHospitalsEachHaveTheirOwn() throws Exception {
		// Given Kemi, facility admin of a second hospital.
		FacilityId ikorodu = hospital("Ikorodu General Hospital", "IKG");
		OperatorSession kemi = admin(ikorodu, "kemi");

		// When both hospitals add GOPD.
		bola.sendFrom(isolo, CLINICS, clinic("GOPD", "Isolo Outpatient")).andExpect(status().isCreated());
		kemi.sendFrom(ikorodu, CLINICS, clinic("GOPD", "Ikorodu Outpatient")).andExpect(status().isCreated());

		// Then each lists only its own.
		bola.read(CLINICS).andExpect(jsonPath("$.items[*].name", contains("Isolo Outpatient")));
		kemi.read(CLINICS).andExpect(jsonPath("$.items[*].name", contains("Ikorodu Outpatient")));
	}

	@Test
	@DisplayName("TC-006-73 | Staff list clinics, and only the facility admin adds them")
	void staffListAndOnlyTheAdminAdds() throws Exception {
		// Given a records officer at Isolo, which has one clinic.
		bola.sendFrom(isolo, CLINICS, clinic("GOPD", "General Outpatient")).andExpect(status().isCreated());
		OperatorSession tunde = join(isolo, "tunde", read(bola.sendFrom(isolo, "/api/v1/facility/invitations",
				person("tunde", ", \"roles\": [\"records_officer\"]")).andExpect(status().isCreated()), "$.joiningCode"));

		// When they list and add, then only listing is allowed.
		tunde.read(CLINICS).andExpect(status().isOk()).andExpect(jsonPath("$.items[*].code", contains("GOPD")));
		tunde.sendFrom(isolo, CLINICS, clinic("ANC", "Antenatal")).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

		// And the operator, who works at no hospital, can do neither.
		operator.read(CLINICS).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FACILITY_NOT_CHOSEN"));
		operator.sendFrom(isolo, CLINICS, clinic("ANC", "Antenatal")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FACILITY_NOT_CHOSEN"));
		assertEquals(1, clinicsAtIsolo());
	}

	@Test
	@DisplayName("TC-006-74 | A clinic sent twice with one key is made once")
	void clinicSentTwiceIsMadeOnce() throws Exception {
		// Given Bola, whose first answer was lost.
		String key = Ids.newId().toString();
		String first = read(addWithKey(key).andExpect(status().isCreated()), "$.id");

		// When the same request is sent again, then it gets the first answer and makes nothing new.
		ResultActions again = addWithKey(key).andExpect(status().isCreated())
				.andExpect(header().string("Idempotent-Replayed", "true"));
		assertEquals(first, read(again, "$.id"));
		assertEquals(1, clinicsAtIsolo());
	}

	private ResultActions addWithKey(String key) throws Exception {
		return mockMvc.perform(post(CLINICS).contentType(MediaType.APPLICATION_JSON).with(csrf()).cookie(bola.cookie())
				.header("Idempotency-Key", key).header("X-Facility-Context", isolo.toString())
				.content(clinic("GOPD", "General Outpatient")));
	}
}
