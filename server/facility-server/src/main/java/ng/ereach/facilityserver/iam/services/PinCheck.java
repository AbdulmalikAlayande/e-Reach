package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.iam.entities.UserAccount;
import ng.ereach.facilityserver.iam.repositories.UserAccountRepository;
import ng.ereach.shared.errors.RecordNotFoundException;
import ng.ereach.shared.id.UserId;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Checks the PIN of someone already signed in. The third wrong one means a full sign-in (PRD F2, D-053). */
@Component
class PinCheck {

	private static final int MAX_FAILURES = 3;

	enum Result { RIGHT, WRONG, SIGN_IN_AGAIN }

	private final UserAccountRepository userAccountRepository;
	private final PasswordEncoder passwordEncoder;

	PinCheck(UserAccountRepository userAccountRepository, PasswordEncoder passwordEncoder) {
		this.userAccountRepository = userAccountRepository;
		this.passwordEncoder = passwordEncoder;
	}

	/** Runs in the caller's transaction, which must commit whatever the result. The lock makes guesses count singly. */
	Result check(UserId userId, String pin) {
		UserAccount account = userAccountRepository.findLockedById(userId)
				.orElseThrow(() -> new RecordNotFoundException("This account no longer exists."));
		if (account.getPinFailures() >= MAX_FAILURES) {
			return Result.SIGN_IN_AGAIN; // used up, perhaps in another session
		}
		if (account.getPinHash() != null && passwordEncoder.matches(pin, account.getPinHash())) {
			account.setPinFailures(0);
			return Result.RIGHT;
		}
		account.setPinFailures(account.getPinFailures() + 1);
		return account.getPinFailures() >= MAX_FAILURES ? Result.SIGN_IN_AGAIN : Result.WRONG;
	}

	/** A full sign-in gives the three tries back. */
	void forgetFailures(UserId userId) {
		userAccountRepository.findLockedById(userId).ifPresent(account -> account.setPinFailures(0));
	}
}
