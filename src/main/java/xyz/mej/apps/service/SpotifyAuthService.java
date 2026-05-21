package xyz.mej.apps.service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.micronaut.context.annotation.Value;
import jakarta.inject.Singleton;
import org.json.JSONObject;
import xyz.mej.apps.config.SpotifyClientConfig;
import xyz.mej.apps.repository.SpotifyToken;
import xyz.mej.apps.repository.SQLiteTokenRepository;

/**
 * Service for handling Spotify authentication operations.
 * Manages OAuth2 token retrieval and refreshing, with persistence across restarts.
 */
@Singleton
public class SpotifyAuthService {
    private final Logger log = LoggerFactory.getLogger(SpotifyAuthService.class);

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final SQLiteTokenRepository tokenRepository;

    // volatile so the null-check in getAccessToken is safe across scheduler + HTTP threads
    private volatile String accessToken;
    private volatile String refreshToken;
    private volatile LocalDateTime tokenExpirationTime;

    // guards the one-time load from the DB so we don't hit it on every call
    private volatile boolean loaded = false;

    public SpotifyAuthService(
            SpotifyClientConfig clientConfig,
            @Value("${spotify.redirect.uri}") String redirectUri,
            SQLiteTokenRepository tokenRepository) {
        this.clientId = clientConfig.getId();
        this.clientSecret = clientConfig.getSecret();
        this.redirectUri = redirectUri;
        this.tokenRepository = tokenRepository;
    }

    public String getAuthorizationUrl() {
        return "https://accounts.spotify.com/authorize?" +
                "client_id=" + clientId +
                "&response_type=code" +
                "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8) +
                "&scope=user-read-recently-played";
    }

    public void handleAuthorizationCode(String code) {
        try {
            URL url = new URL("https://accounts.spotify.com/api/token");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("Authorization", "Basic " + base64Credentials());

            String postData = String.format("grant_type=authorization_code&code=%s&redirect_uri=%s",
                    URLEncoder.encode(code, StandardCharsets.UTF_8),
                    URLEncoder.encode(redirectUri, StandardCharsets.UTF_8));

            try (OutputStream os = conn.getOutputStream()) {
                os.write(postData.getBytes(StandardCharsets.UTF_8));
            }

            if (conn.getResponseCode() >= 400) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getErrorStream()))) {
                    log.error("Error response from Spotify: {}", br.lines().collect(Collectors.joining()));
                }
                throw new RuntimeException("Authorization failed");
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                JSONObject json = new JSONObject(br.lines().collect(Collectors.joining()));
                this.accessToken = json.getString("access_token");
                this.refreshToken = json.getString("refresh_token");
                this.tokenExpirationTime = LocalDateTime.now().plusSeconds(json.getInt("expires_in"));
                this.loaded = true;
            }

            persistToken();
            log.info("Authorization successful, token persisted");

        } catch (Exception e) {
            log.error("Error handling authorization code", e);
            throw new RuntimeException("Authorization failed", e);
        }
    }

    public void refreshAccessToken() {
        if (refreshToken == null) {
            throw new IllegalStateException("No refresh token available — user must re-authenticate via /api/login");
        }
        try {
            URL url = new URL("https://accounts.spotify.com/api/token");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("Authorization", "Basic " + base64Credentials());

            String postData = String.format("grant_type=refresh_token&refresh_token=%s", refreshToken);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(postData.getBytes(StandardCharsets.UTF_8));
            }

            if (conn.getResponseCode() >= 400) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getErrorStream()))) {
                    log.error("Error response from Spotify: {}", br.lines().collect(Collectors.joining()));
                }
                throw new RuntimeException("Token refresh failed");
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                JSONObject json = new JSONObject(br.lines().collect(Collectors.joining()));
                this.accessToken = json.getString("access_token");
                this.tokenExpirationTime = LocalDateTime.now().plusSeconds(json.getInt("expires_in"));
                // Spotify may issue a new refresh token; use it if provided
                if (json.has("refresh_token")) {
                    this.refreshToken = json.getString("refresh_token");
                }
            }

            persistToken();
            log.info("Token refreshed and persisted, expires {}", tokenExpirationTime);

        } catch (Exception e) {
            log.error("Error refreshing access token", e);
            throw new RuntimeException("Token refresh failed", e);
        }
    }

    /**
     * Returns a valid access token, transparently handling expiry and recovery from storage.
     * Throws if no token is available and the user needs to log in.
     */
    public String getAccessToken() {
        if (!loaded) {
            tryLoadFromStorage();
        }
        if (tokenExpirationTime == null) {
            throw new IllegalStateException("No Spotify token available — visit /api/login to authenticate");
        }
        if (LocalDateTime.now().isAfter(tokenExpirationTime)) {
            refreshAccessToken();
        }
        return accessToken;
    }

    // --- private helpers ---

    private void tryLoadFromStorage() {
        loaded = true; // set before the DB call so concurrent callers don't all pile in
        tokenRepository.getLatestToken().ifPresentOrElse(token -> {
            this.refreshToken = token.getRefreshToken();
            if (!token.isExpired()) {
                this.accessToken = token.getAccessToken();
                this.tokenExpirationTime = token.getExpiresAt();
                log.info("Restored valid token from storage, expires {}", tokenExpirationTime);
            } else if (token.getRefreshToken() != null) {
                log.info("Persisted token is expired, refreshing with stored refresh token");
                refreshAccessToken();
            } else {
                log.warn("Persisted token is expired and has no refresh token — re-authentication required");
            }
        }, () -> log.info("No persisted token found — user must authenticate via /api/login"));
    }

    private void persistToken() {
        try {
            tokenRepository.saveToken(new SpotifyToken(accessToken, refreshToken, tokenExpirationTime));
        } catch (Exception e) {
            // Non-fatal: the token is valid in memory; log and continue
            log.error("Failed to persist token to storage", e);
        }
    }

    private String base64Credentials() {
        return Base64.getEncoder().encodeToString(
                (clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8));
    }
}
