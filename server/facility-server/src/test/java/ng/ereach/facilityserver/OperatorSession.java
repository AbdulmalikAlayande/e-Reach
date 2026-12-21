package ng.ereach.facilityserver;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import ng.ereach.facilityserver.iam.services.AuthenticatorSecretGenerator;
import ng.ereach.facilityserver.iam.services.AuthenticatorSecretGenerator.Algorithm;
import ng.ereach.shared.id.Ids;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A signed-in person, usually Amina Bello, the first platform operator of a new server, through the real endpoints. */
public final class OperatorSession {

	private final MockMvc mockMvc;
	private Cookie cookie;
	private String authenticatorKey;

	private OperatorSession(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	/** Empties the database, adds the LGAs LA-ISL (Lagos) and OG-ABN (Ogun), and signs the operator in. */
	public static OperatorSession onANewServer(MockMvc mockMvc, String databaseUrl) throws Exception {
		JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(databaseUrl, "ereach_owner", "ereach_owner"));
		owner.execute("TRUNCATE audit_event, idempotency_record, invitation, sign_in_throttle, mfa_challenge, mfa_method, practitioner_profile, "
				+ "role_assignment, facility_membership, user_security_key, facility_setting, clinic, facility, lga, state");
		owner.update("DELETE FROM user_account WHERE kind = 'person'");
		owner.update("INSERT INTO state (code, name) VALUES ('LA', 'Lagos'), ('OG', 'Ogun')");
		owner.update("INSERT INTO lga (code, state_code, name) VALUES ('LA-ISL', 'LA', 'Isolo'), ('OG-ABN', 'OG', 'Abeokuta North')");

		OperatorSession session = new OperatorSession(mockMvc);
		session.send("/api/v1/setup/platform-operator", """
				{"fullName": "Amina Bello", "username": "amina.bello", "email": "amina.bello@primexhospital.ng",
				 "password": "Ikeja-General-26", "pin": "4821"}
				""", Ids.newId().toString()).andExpect(status().isCreated());
		return signIn(mockMvc, "amina.bello", "Ikeja-General-26");
	}

	/** Signs a person in, setting up an authenticator app first when sign-in asks for it. */
	public static OperatorSession signIn(MockMvc mockMvc, String username, String password) throws Exception {
		OperatorSession session = new OperatorSession(mockMvc);
		ResultActions answer = session.send("/api/v1/auth/sign-in", "{\"username\": \"" + username + "\", \"password\": \""
				+ password + "\"}", null).andExpect(status().isOk());
		session.keepCookie(answer);
		if (!"MFA_SETUP".equals(JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.next"))) {
			return session;
		}
		session.setUpMfa();
		return session;
	}

	/** Posts JSON in this session with a CSRF token; a null key leaves the Idempotency-Key header out. */
	public ResultActions send(String path, String json, String idempotencyKey) throws Exception {
		var request = post(path).contentType(MediaType.APPLICATION_JSON).content(json).with(csrf());
		if (idempotencyKey != null) {
			request.header("Idempotency-Key", idempotencyKey);
		}
		if (cookie != null) {
			request.cookie(cookie);
		}
		return mockMvc.perform(request);
	}

	/** Chooses the facility to work in, and takes the new session cookie. */
	public ResultActions choose(Object facilityId) throws Exception {
		ResultActions answer = send("/api/v1/auth/select-facility", "{\"facilityId\": \"" + facilityId + "\"}", null);
		if (answer.andReturn().getResponse().getStatus() == 200) {
			keepCookie(answer);
		}
		return answer;
	}

	/** Joins a facility with a code and a PIN, and takes the new session cookie. */
	public ResultActions join(String joiningCode, String pin) throws Exception {
		ResultActions answer = send("/api/v1/auth/join-facility",
				"{\"joiningCode\": \"" + joiningCode + "\", \"pin\": \"" + pin + "\"}", null);
		if (answer.andReturn().getResponse().getStatus() == 200) {
			keepCookie(answer);
		}
		return answer;
	}

	/** Sets up an authenticator app, which finishes a sign-in that was waiting for it. */
	public void setUpMfa() throws Exception {
		authenticatorKey = JsonPath.read(send("/api/v1/auth/mfa/setup", "{\"method\": \"totp\"}", Ids.newId().toString())
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.manualEntryKey");
		keepCookie(send("/api/v1/auth/mfa/confirm", "{\"method\": \"totp\", \"code\": \"" + code(0) + "\"}",
				Ids.newId().toString()).andExpect(status().isOk()));
	}

	/** The app's next code, which is accepted even just after the current one was used. */
	public String nextCode() {
		return code(1);
	}

	private String code(int stepsAhead) {
		return AuthenticatorSecretGenerator.generateCode(AuthenticatorSecretGenerator.decodeBase32(authenticatorKey),
				Instant.now().getEpochSecond() / 30 + stepsAhead, Algorithm.SHA1, 6);
	}

	/** Posts JSON from a screen that was loaded under this facility. */
	public ResultActions sendFrom(Object facilityId, String path, String json) throws Exception {
		return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json).with(csrf())
				.header("Idempotency-Key", Ids.newId().toString())
				.header("X-Facility-Context", facilityId.toString()).cookie(cookie));
	}

	public ResultActions read(String path) throws Exception {
		return mockMvc.perform(get(path).cookie(cookie));
	}

	public Cookie cookie() {
		return cookie;
	}

	private void keepCookie(ResultActions result) {
		cookie = result.andReturn().getResponse().getCookie("SESSION");
	}
}
