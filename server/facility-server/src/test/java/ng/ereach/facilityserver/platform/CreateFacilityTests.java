package ng.ereach.facilityserver.platform;

import com.jayway.jsonpath.JsonPath;
import ng.ereach.facilityserver.OperatorSession;
import ng.ereach.facilityserver.PostgresIntegrationTest;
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

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-006, part 5: a platform operator creates a hospital (item 9), through the real endpoint and PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
class CreateFacilityTests extends PostgresIntegrationTest {

	private static final String FACILITIES = "/api/v1/platform/facilities";

	@Value("${spring.datasource.url}")
	String databaseUrl;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	JdbcTemplate jdbcTemplate;

	private OperatorSession operator;

	@BeforeEach
	void signTheOperatorIn() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
	}

	private ResultActions create(String json) throws Exception {
		return operator.send(FACILITIES, json, Ids.newId().toString());
	}

	private static String isolo(String prefix, String nhfrCode, String stateCode, String lgaCode) {
		return """
				{"name": "Isolo General Hospital", "type": "secondary", "stateCode": "%s", "lgaCode": "%s",
				 "nhfrCode": "%s", "hospitalNumberPrefix": "%s"}
				""".formatted(stateCode, lgaCode, nhfrCode, prefix);
	}

	private int facilities() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM facility", Integer.class);
	}

	@Test
	@DisplayName("TC-006-63 | A platform operator creates a hospital")
	void operatorCreatesAHospital() throws Exception {
		// Given a signed-in operator.

		// When they create a hospital with every field.
		String answer = create("""
				{"name": "Isolo General Hospital", "type": "secondary", "stateCode": "LA", "lgaCode": "LA-ISL",
				 "nhfrCode": "NG-001", "stateRegistrationNumber": "LAG/123", "stateRegistrationAgency": "HEFAMAA",
				 "address": "12 Isolo Road", "phoneNumber": "+2348031234567", "hospitalNumberPrefix": "IGH"}
				""")
				// Then the answer carries the fields as sent.
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Isolo General Hospital"))
				.andExpect(jsonPath("$.type").value("secondary"))
				.andExpect(jsonPath("$.stateCode").value("LA"))
				.andExpect(jsonPath("$.lgaCode").value("LA-ISL"))
				.andExpect(jsonPath("$.nhfrCode").value("NG-001"))
				.andExpect(jsonPath("$.stateRegistrationNumber").value("LAG/123"))
				.andExpect(jsonPath("$.stateRegistrationAgency").value("HEFAMAA"))
				.andExpect(jsonPath("$.address").value("12 Isolo Road"))
				.andExpect(jsonPath("$.phoneNumber").value("+2348031234567"))
				.andExpect(jsonPath("$.hospitalNumberPrefix").value("IGH"))
				.andExpect(jsonPath("$.status").value("active"))
				.andReturn().getResponse().getContentAsString();

		// And the saved row names the operator as its author.
		UUID id = UUID.fromString(JsonPath.read(answer, "$.id"));
		assertEquals(7, id.version());
		assertEquals(jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE kind = 'person'", UUID.class),
				jdbcTemplate.queryForObject("SELECT created_by FROM facility WHERE id = ?", UUID.class, id));
	}

	@Test
	@DisplayName("TC-006-64 | The optional details may be left out or blank")
	void optionalDetailsMayBeLeftOut() throws Exception {
		// Given a signed-in operator.

		// When they create a hospital with no national code, and a blank address and phone.
		create("""
				{"name": "Isolo General Hospital", "type": "secondary", "stateCode": "LA", "lgaCode": "LA-ISL",
				 "address": " ", "phoneNumber": "", "hospitalNumberPrefix": "IGH"}
				""").andExpect(status().isCreated());

		// Then nothing is stored for them.
		Map<String, Object> row = jdbcTemplate.queryForMap(
				"SELECT nhfr_code, state_registration_number, address, phone_number FROM facility");
		row.forEach((column, value) -> assertNull(value, column));
	}

	@Test
	@DisplayName("TC-006-65 | Only a platform operator creates hospitals")
	void onlyAnOperatorCreatesHospitals() throws Exception {
		// Given no session, when a hospital is created, then a sign-in is needed.
		mockMvc.perform(post(FACILITIES).contentType(MediaType.APPLICATION_JSON)
						.content(isolo("IGH", "NG-001", "LA", "LA-ISL"))
						.header("Idempotency-Key", Ids.newId().toString()).with(csrf()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

		// And given an operator whose flag is removed after signing in, the next request is refused.
		jdbcTemplate.execute("SELECT set_config('app.user_id', '" + SystemActors.INSTALLER.uuid() + "', true); "
				+ "UPDATE user_account SET is_platform_operator = false WHERE kind = 'person'");
		create(isolo("IGH", "NG-001", "LA", "LA-ISL"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
		assertEquals(0, facilities());
	}

	@Test
	@DisplayName("TC-006-66 | A taken prefix or national code has its own answer")
	void takenPrefixOrCodeHasItsOwnAnswer() throws Exception {
		// Given a hospital with prefix IGH and national code NG-001.
		create(isolo("IGH", "NG-001", "LA", "LA-ISL")).andExpect(status().isCreated());

		// When another takes the prefix, and then one takes the code, then each has its own answer.
		create(isolo("IGH", "NG-002", "LA", "LA-ISL"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("HOSPITAL_PREFIX_TAKEN"));
		create(isolo("ISO", "NG-001", "LA", "LA-ISL"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("FACILITY_CODE_TAKEN"));
		assertEquals(1, facilities());
	}

	@Test
	@DisplayName("TC-006-67 | The LGA must be in the state")
	void lgaMustBeInTheState() throws Exception {
		// Given LGA LA-ISL, which is in Lagos.

		// When a hospital is created in Ogun with it, and then with an LGA that does not exist, then both are refused.
		create(isolo("IGH", "NG-001", "OG", "LA-ISL"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("UNKNOWN_LGA"));
		create(isolo("IGH", "NG-001", "LA", "LA-99"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("UNKNOWN_LGA"));
		assertEquals(0, facilities());
	}

	@Test
	@DisplayName("TC-006-68 | Wrong fields are refused together")
	void wrongFieldsAreRefusedTogether() throws Exception {
		// Given a signed-in operator.

		// When four fields are wrong.
		create("""
				{"name": " ", "type": "hospital", "stateCode": "LA", "lgaCode": "LA-ISL",
				 "stateRegistrationNumber": "LAG/123", "hospitalNumberPrefix": "gh"}
				""")
				// Then one problem lists all four.
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[*].field",
						containsInAnyOrder("name", "type", "stateRegistration", "hospitalNumberPrefix")));
		assertEquals(0, facilities());
	}
}
