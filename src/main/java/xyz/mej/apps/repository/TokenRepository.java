package xyz.mej.apps.repository;

import java.util.Optional;

public interface TokenRepository {
    void saveToken(SpotifyToken token);
    Optional<SpotifyToken> getLatestToken();
}
