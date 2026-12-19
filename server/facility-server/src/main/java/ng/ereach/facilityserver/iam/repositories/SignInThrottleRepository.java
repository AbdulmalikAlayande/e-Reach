package ng.ereach.facilityserver.iam.repositories;

import ng.ereach.facilityserver.iam.entities.SignInThrottle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;

public interface SignInThrottleRepository extends JpaRepository<SignInThrottle, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select throttle from SignInThrottle throttle
			where throttle.username = :username and throttle.clientIp = :clientIp
			""")
	Optional<SignInThrottle> findForUpdate(@Param("username") String username,
										   @Param("clientIp") java.net.InetAddress clientIp);

	void deleteByUsernameAndClientIp(String username, java.net.InetAddress clientIp);
}
