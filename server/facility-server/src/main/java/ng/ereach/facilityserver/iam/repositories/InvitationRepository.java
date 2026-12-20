package ng.ereach.facilityserver.iam.repositories;

import jakarta.persistence.LockModeType;
import ng.ereach.facilityserver.iam.entities.Invitation;
import ng.ereach.shared.id.FacilityId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Cancelled and replaced invitations are never returned: Invitation carries @SoftDelete. */
public interface InvitationRepository extends JpaRepository<Invitation, UUID> {

	/** Every unused invitation of a facility, expired ones included. */
	List<Invitation> findByFacilityIdAndAcceptedAtIsNull(FacilityId facilityId);

	/** The unused invitation of one person, expired or not. */
	List<Invitation> findByFacilityIdAndEmailAndAcceptedAtIsNull(FacilityId facilityId, String email);

	Optional<Invitation> findByCodeHash(byte[] codeHash);

	/** Holds the invitation until the transaction ends, so one code cannot be accepted twice at once. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Invitation> findLockedByCodeHash(byte[] codeHash);
}
