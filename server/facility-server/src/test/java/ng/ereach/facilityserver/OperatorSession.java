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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A new server whose first platform operator, Amina Bello, has finished signing in through the real endpoints. */
public final class OperatorSession {

	private static final String PASSWORD = "{\"username\": \"amina.bello\", \"password\": \"Ikeja-General-26\"}";

	private final MockMvc mockMvc;
	private Cookie cookie;

	private OperatorSession(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	/** Empties the database, adds the LGAs LA-ISL (Lagos) and OG-ABN (Ogun), and signs the operator in. */
	public static OperatorSession onANewServer(MockMvc mockMvc, String databaseUrl) throws Exception {
		JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(databaseUrl, "ereach_owner", "ereach_owner"));
		owner.execute("TRUNCATE idempotency_record, invitation, sign_in_throttle, mfa_challenge, mfa_method, practitioner_profile, "
				+ "role_assignment, facility_membership, user_security_key, facility_setting, clinic, facility, lga, state");
		owner.update("DELETE FROM user_account WHERE kind = 'person'");
		owner.update("INSERT INTO state (code, name) VALUES ('LA', 'Lagos'), ('OG', 'Ogun')");
		owner.update("INSERT INTO lga (code, state_code, name) VALUES ('LA-ISL', 'LA', 'Isolo'), ('OG-ABN', 'OG', 'Abeokuta North')");

		OperatorSession session = new OperatorSession(mockMvc);
		session.send("/api/v1/setup/platform-operator", """
				{"fullName": "Amina Bello", "username": "amina.bello", "email": "amina.bello@primexhospital.ng",
				 "password": "Ikeja-General-26", "pin": "4821"}
				""", Ids.newId().toString()).andExpect(status().isCreated());
		session.keepCookie(session.send("/api/v1/auth/sign-in", PASSWORD, Ids.newId().toString()).andExpect(status().isOk()));
		String key = JsonPath.read(session.send("/api/v1/auth/mfa/setup", "{\"method\": \"totp\"}", Ids.newId().toString())
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.manualEntryKey");
		String code = AuthenticatorSecretGenerator.generateCode(AuthenticatorSecretGenerator.decodeBase32(key),
				Instant.now().getEpochSecond() / 30, Algorithm.SHA1, 6);
		session.keepCookie(session.send("/api/v1/auth/mfa/confirm", "{\"method\": \"totp\", \"code\": \"" + code + "\"}",
				Ids.newId().toString()).andExpect(status().isOk()));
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

	private void keepCookie(ResultActions result) {
		cookie = result.andReturn().getResponse().getCookie("SESSION");
	}
}
