package ng.ereach.facilityserver.iam.repositories;

import jakarta.persistence.LockModeType;
import ng.ereach.facilityserver.iam.entities.UserAccount;
import ng.ereach.shared.id.UserId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Soft-deleted accounts are never returned: UserAccount carries @SoftDelete. */
public interface UserAccountRepository extends JpaRepository<UserAccount, UserId> {

    /** Whether a live account already holds this username, ignoring case (D-021). */
    boolean existsByUsernameIgnoreCase(String username);

    /** Whether a live account already holds this email, which is stored in lower case. */
    boolean existsByEmail(String email);

    /** The account, locked until the transaction ends, so changes to it wait for each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM UserAccount a WHERE a.id = :id")
    Optional<UserAccount> findLockedById(@Param("id") UserId id);

    Optional<UserAccount> findByEmail(String email);

    /** Every live platform operator, confirmed or not. */
    List<UserAccount> findByPlatformOperatorTrue();

    Optional<UserAccount> findByUsernameIgnoreCase(String username);
}
