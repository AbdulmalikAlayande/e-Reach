package ng.ereach.facilityserver.access.internal;

import ng.ereach.facilityserver.access.SubjectLookup;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** Reads the policies from the release at startup, never from the database (ADR-008). */
@Configuration
class AccessConfiguration {

	/** Also keeps a copy in the database, because audit events name the version they were decided under. */
	@Bean
	PolicySet policySet(SubjectLookup subjectLookup, JdbcTemplate jdbcTemplate) throws IOException {
		Map<String, String> files = policyFiles();
		PolicySet policySet = PolicySet.read(files, subjectLookup.knownRoles());
		jdbcTemplate.update("INSERT INTO policy_set (version, definition) VALUES (?, ?::jsonb) ON CONFLICT DO NOTHING",
				policySet.version(), JsonMapper.builder().build().writeValueAsString(files));
		return policySet;
	}

	static Map<String, String> policyFiles() throws IOException {
		Map<String, String> files = new TreeMap<>();
		for (Resource file : new PathMatchingResourcePatternResolver().getResources("classpath:policies/*.yaml")) {
			files.put(file.getFilename(), file.getContentAsString(StandardCharsets.UTF_8));
		}
		return files;
	}
}
