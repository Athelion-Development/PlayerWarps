package dev.revivalo.playerwarps.warp;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Hashes the passwords of warps. A hash looks like
 * {@code $pbkdf2$<iterations>$<salt>$<hash>}, salt and hash in Base64 without padding.
 */
final class WarpPassword {
    private static final String PREFIX = "$pbkdf2$";
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    // A password is checked on the main thread when a player teleports, so this stays cheap.
    private static final int ITERATIONS = 10_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private WarpPassword() {
    }

    /**
     * A password typed by a player is at most 15 characters long, so it cannot be mistaken
     * for a hash.
     */
    static boolean isHashed(String stored) {
        return stored.startsWith(PREFIX);
    }

    static String hash(String password) {
        final byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);

        final Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
        return PREFIX + ITERATIONS + "$" + encoder.encodeToString(salt) + "$"
                + encoder.encodeToString(derive(password, salt, ITERATIONS));
    }

    /**
     * @param stored    the hash kept with the warp, null when it has no password
     * @param candidate what the player typed
     */
    static boolean matches(String stored, String candidate) {
        if (stored == null || candidate == null) {
            return false;
        }

        if (!isHashed(stored)) {
            return stored.equals(candidate);
        }

        final String[] parts = stored.substring(PREFIX.length()).split("\\$");
        if (parts.length != 3) {
            return false;
        }

        try {
            final byte[] salt = Base64.getDecoder().decode(parts[1]);
            final byte[] expected = Base64.getDecoder().decode(parts[2]);
            return MessageDigest.isEqual(expected, derive(candidate, salt, Integer.parseInt(parts[0])));
        } catch (IllegalArgumentException ex) {
            // Not a hash this plugin wrote - nothing can match it.
            return false;
        }
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        final PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot hash a warp password", ex);
        } finally {
            spec.clearPassword();
        }
    }
}
