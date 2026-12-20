package ng.ereach.facilityserver.iam.services;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Makes joining codes such as {@code ereach.local/K7QF-9M2X-TR4H-W8NC} (D-032, D-050): the address of this server, then
 * 16 characters that hold 80 random bits. That is far too many to guess, so a plain SHA-256 is enough to store.
 */
@Component
class JoiningCodes {

	/** No I, L, O or U, which are easily mistaken on paper. */
	private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
	private static final int LENGTH = 16;

	private final SecureRandom random = new SecureRandom();
	private final String serverAddress;

	JoiningCodes(@Value("${ereach.server.address}") String serverAddress) {
		if (!serverAddress.matches("[A-Za-z0-9.-]+(:[0-9]{1,5})?")) {
			throw new IllegalArgumentException("ereach.server.address must be a host name or IP address, with an optional port");
		}
		this.serverAddress = serverAddress;
	}

	/** 16 new random characters, without dashes. */
	String newSecret() {
		StringBuilder secret = new StringBuilder(LENGTH);
		for (int i = 0; i < LENGTH; i++) {
			secret.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
		}
		return secret.toString();
	}

	/** The code as the invited person receives it. */
	String codeFor(String secret) {
		return serverAddress + "/" + String.join("-", secret.split("(?<=\\G.{4})"));
	}

	/**
	 * The 16 characters of a code as someone typed it, with or without the address and the dashes, or null when it
	 * cannot be one. O is read as 0, and I and L as 1, because the code never contains them.
	 */
	@Nullable String secretIn(String typed) {
		String secret = typed.substring(typed.lastIndexOf('/') + 1).replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT)
				.replace('O', '0').replace('I', '1').replace('L', '1');
		return secret.matches("[" + ALPHABET + "]{" + LENGTH + "}") ? secret : null;
	}

	byte[] hash(String secret) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.US_ASCII));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Every Java runtime has SHA-256", e);
		}
	}
}
