package xyz.mej.apps.util;

import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.Base64;

public class PKCEUtils {
    public static class PKCEPair {
        private final String codeVerifier;
        private final String codeChallenge;

        public PKCEPair(String verifier, String challenge) {
            this.codeVerifier = verifier;
            this.codeChallenge = challenge;
        }

        public String getCodeVerifier() { return codeVerifier; }
        public String getCodeChallenge() { return codeChallenge; }
    }

    public static PKCEPair generatePKCEPair() {
        String verifier = generateCodeVerifier();
        String challenge = generateCodeChallenge(verifier);
        return new PKCEPair(verifier, challenge);
    }

    private static String generateCodeVerifier() {
        SecureRandom secureRandom = new SecureRandom();
        byte[] codeVerifier = new byte[32];
        secureRandom.nextBytes(codeVerifier);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(codeVerifier);
    }

    private static String generateCodeChallenge(String codeVerifier) {
        try {
            byte[] bytes = codeVerifier.getBytes("US-ASCII");
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(bytes);
            byte[] digest = md.digest();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}