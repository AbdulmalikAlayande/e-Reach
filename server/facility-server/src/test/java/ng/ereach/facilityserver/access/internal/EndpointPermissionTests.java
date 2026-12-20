package ng.ereach.facilityserver.access.internal;

import ng.ereach.facilityserver.PostgresIntegrationTest;
import ng.ereach.facilityserver.access.RequiresPermission;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ER-008, part 1: fails the build when an endpoint is added without a permission, so a new one cannot be forgotten. */
@SpringBootTest
class EndpointPermissionTests extends PostgresIntegrationTest {

	/** Open to people who are not signed in yet, or about the session itself. */
	private static final List<String> NO_PERMISSION_NEEDED =
			List.of("/api/v1/auth/", "/api/v1/setup/", "/api/v1/invitations/accept");

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping endpoints;

	@Autowired
	PolicySet policySet;

	@Test
	@DisplayName("TC-008-05 | No endpoint is forgotten")
	void noEndpointIsForgotten() {
		// Given the running server.
		List<String> forgotten = new ArrayList<>();
		List<String> checked = new ArrayList<>();

		// When every endpoint of e-Reach is listed.
		endpoints.getHandlerMethods().forEach((mapping, method) -> {
			if (!method.getBeanType().getName().startsWith("ng.ereach.")) {
				return;
			}
			for (String path : mapping.getPatternValues()) {
				if (NO_PERMISSION_NEEDED.stream().anyMatch(path::startsWith)) {
					continue;
				}
				checked.add(path);
				RequiresPermission required = method.getMethodAnnotation(RequiresPermission.class);
				if (required == null || !policySet.covers(required.value())) {
					forgotten.add(path);
				}
			}
		});

		// Then each declares an action that some policy allows.
		assertTrue(checked.contains("/api/v1/facility/invitations"), checked.toString());
		assertEquals(List.of(), forgotten);
	}
}
