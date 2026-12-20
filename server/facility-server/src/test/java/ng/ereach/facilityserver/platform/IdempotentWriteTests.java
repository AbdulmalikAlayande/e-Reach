package ng.ereach.facilityserver.platform;

import com.jayway.jsonpath.JsonPath;
import ng.ereach.facilityserver.OperatorSession;
import ng.ereach.facilityserver.PostgresIntegrationTest;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.SystemActors;
import ng.ereach.shared.id.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ER-005: a write sent twice is applied once (PRD section 8, rule 5), proved by creating hospitals. */
@SpringBootTest(properties = "ereach.idempotency.wait=1s")
@AutoConfigureMockMvc
class IdempotentWriteTests extends PostgresIntegrationTest {

	private static final String FACILITIES = "/api/v1/platform/facilities";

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
	private final String key = Ids.newId().toString();

	@BeforeEach
	void signTheOperatorIn() throws Exception {
		operator = OperatorSession.onANewServer(mockMvc, databaseUrl);
		operatorId = new UserId(jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE kind = 'person'", UUID.class));
	}

	private static String hospital(String name, String prefix) {
		return """
				{"name": "%s", "type": "secondary", "stateCode": "LA", "lgaCode": "LA-ISL", "hospitalNumberPrefix": "%s"}
				""".formatted(name, prefix);
	}

	private static String idOf(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

	private int facilities() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM facility", Integer.class);
	}

	private int storedAnswersSeenBy(FacilityContext context) {
		return FacilityContext.callWithContext(context, this::storedAnswersSeen);
	}

	private int storedAnswersSeen() {
		return transaction.execute(_ -> jdbcTemplate.queryForObject("SELECT COUNT(*) FROM idempotency_record", Integer.class));
	}

	@Test
	@DisplayName("TC-005-01 | A retried write returns the first answer")
	void retriedWriteReturnsTheFirstAnswer() throws Exception {
		// Given a hospital created with a key.
		String first = idOf(operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key)
				.andExpect(status().isCreated())
				.andExpect(header().doesNotExist("Idempotent-Replayed")));

		// When the same request is sent again with the same key.
		ResultActions second = operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key);

		// Then the first answer comes back, marked as a repeat, and there is still one hospital.
		second.andExpect(status().isCreated()).andExpect(header().string("Idempotent-Replayed", "true"));
		assertEquals(first, idOf(second));
		assertEquals(1, facilities());
	}

	@Test
	@DisplayName("TC-005-02 | A write needs a key")
	void writeNeedsAKey() throws Exception {
		// Given a signed-in operator.

		// When a hospital is created with no key, and then with one that is not a UUID, then both are refused.
		for (String badKey : new String[] {null, "hospital-1"}) {
			operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), badKey)
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_MISSING"));
		}
		assertEquals(0, facilities());
	}

	@Test
	@DisplayName("TC-005-03 | A key belongs to one request")
	void keyBelongsToOneRequest() throws Exception {
		// Given a hospital created with a key.
		operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key).andExpect(status().isCreated());

		// When a different body is sent with the same key.
		operator.send(FACILITIES, hospital("Ikorodu General Hospital", "IKGH"), key)
				// Then it is refused, and nothing is created.
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
		assertEquals(1, facilities());
	}

	@Test
	@DisplayName("TC-005-04 | A refused request is not remembered")
	void refusedRequestIsNotRemembered() throws Exception {
		// Given a request refused because its prefix is wrong.
		operator.send(FACILITIES, hospital("Isolo General Hospital", "igh"), key)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

		// When the corrected body is sent with the same key, then it is accepted.
		operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key).andExpect(status().isCreated());
	}

	@Test
	@DisplayName("TC-005-05 | Copies sent together are applied once")
	void copiesSentTogetherAreAppliedOnce() throws Exception {
		// Given a signed-in operator.
		CountDownLatch start = new CountDownLatch(1);
		Set<String> ids = new HashSet<>();

		// When ten copies of one request are sent at the same moment.
		try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
			List<Future<MockHttpServletResponse>> answers = new ArrayList<>();
			for (int i = 0; i < 10; i++) {
				answers.add(pool.submit(() -> {
					start.await();
					return operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key).andReturn().getResponse();
				}));
			}
			start.countDown();
			for (Future<MockHttpServletResponse> answer : answers) {
				assertEquals(201, answer.get().getStatus());
				ids.add(JsonPath.read(answer.get().getContentAsString(), "$.id"));
			}
		}

		// Then all ten get the same hospital.
		assertEquals(1, ids.size());
		assertEquals(1, facilities());
	}

	@Test
	@DisplayName("TC-005-06 | A copy does not wait for ever")
	void copyDoesNotWaitForEver() throws Exception {
		// Given another transaction that holds the same key and has not finished.
		try (Connection other = DriverManager.getConnection(databaseUrl, "ereach_app", "ereach_app");
			 Statement statement = other.createStatement()) {
			other.setAutoCommit(false);
			statement.execute("SELECT set_config('app.user_id', '" + operatorId.uuid() + "', true)");
			statement.execute("INSERT INTO idempotency_record (id, user_id, idempotency_key, operation, request_hash, expires_at) "
					+ "VALUES ('" + Ids.newId() + "', '" + operatorId.uuid() + "', '" + key + "', 'POST " + FACILITIES + "', "
					+ "sha256('x'), now() + interval '1 day')");

			// When the request is sent.
			operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key)
					// Then it gives up after the wait.
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("IDEMPOTENCY_REQUEST_IN_PROGRESS"));
			other.rollback();
		}
		assertEquals(0, facilities());
	}

	@Test
	@DisplayName("TC-005-07 | Stored answers are private to the user and the facility")
	void storedAnswersArePrivate() throws Exception {
		// Given a stored answer of the operator, who was in no facility.
		FacilityId facilityId = new FacilityId(UUID.fromString(idOf(
				operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key).andExpect(status().isCreated()))));

		// When it is read in different contexts, then only the operator in no facility sees it.
		assertEquals(1, storedAnswersSeenBy(FacilityContext.forUserOnly(operatorId)));
		assertEquals(0, storedAnswersSeenBy(FacilityContext.forUserOnly(SystemActors.INSTALLER)));
		assertEquals(0, storedAnswersSeenBy(FacilityContext.forFacility(facilityId, operatorId)));
		assertEquals(0, storedAnswersSeen());
	}

	@Test
	@DisplayName("TC-005-08 | An expired key can be used again")
	void expiredKeyCanBeUsedAgain() throws Exception {
		// Given a hospital created with a key whose row has expired.
		operator.send(FACILITIES, hospital("Isolo General Hospital", "IGH"), key).andExpect(status().isCreated());
		FacilityContext.runWithContext(FacilityContext.forUserOnly(operatorId), () -> transaction.executeWithoutResult(_ ->
				assertEquals(1, jdbcTemplate.update("UPDATE idempotency_record SET expires_at = now() - interval '1 minute'"))));

		// When a different hospital is created with the same key.
		operator.send(FACILITIES, hospital("Ikorodu General Hospital", "IKGH"), key).andExpect(status().isCreated());

		// Then both hospitals exist, and only the new answer is stored.
		assertEquals(2, facilities());
		assertEquals(1, storedAnswersSeenBy(FacilityContext.forUserOnly(operatorId)));
	}
}
