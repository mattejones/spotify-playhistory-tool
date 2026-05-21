package xyz.mej.apps.repository;

import java.time.LocalDateTime;

public class SpotifyToken {
    private String accessToken;
    private String refreshToken;
    private LocalDateTime expiresAt;

    public SpotifyToken(String accessToken, String refreshToken, LocalDateTime expiresAt) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiresAt = expiresAt;
    }

    public String getAccessToken() { return accessToken; }
    public String getRefreshToken() { return refreshToken; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public boolean isExpired() { return LocalDateTime.now().isAfter(expiresAt); }
}
