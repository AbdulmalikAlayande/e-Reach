package ng.ereach.facilityserver.access.internal;

import ng.ereach.facilityserver.access.SubjectLookup;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** Reads the policies from the release at startup, never from the database (ADR-008). */
@Configuration
class AccessConfiguration {

	@Bean
	PolicySet policySet(SubjectLookup subjectLookup) throws IOException {
		return PolicySet.read(policyFiles(), subjectLookup.knownRoles());
	}

	static Map<String, String> policyFiles() throws IOException {
		Map<String, String> files = new TreeMap<>();
		for (Resource file : new PathMatchingResourcePatternResolver().getResources("classpath:policies/*.yaml")) {
			files.put(file.getFilename(), file.getContentAsString(StandardCharsets.UTF_8));
		}
		return files;
	}
}
