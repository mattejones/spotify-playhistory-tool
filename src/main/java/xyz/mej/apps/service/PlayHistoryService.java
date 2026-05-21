package xyz.mej.apps.service;

import jakarta.inject.Singleton;
import org.apache.hc.core5.http.ParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import se.michaelthelin.spotify.SpotifyApi;
import se.michaelthelin.spotify.exceptions.SpotifyWebApiException;
import se.michaelthelin.spotify.model_objects.specification.PlayHistory;
import se.michaelthelin.spotify.requests.data.player.GetCurrentUsersRecentlyPlayedTracksRequest;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Date;

/**
 * Service responsible for retrieving play history data from Spotify API.
 */
@Singleton
public class PlayHistoryService {
    private static final Logger log = LoggerFactory.getLogger(PlayHistoryService.class);
    private static final int DEFAULT_LIMIT = 50; // Maximum allowed by Spotify API

    private final SpotifyAuthService spotifyAuthService;
    private final SpotifyApi spotifyApi;

    public PlayHistoryService(SpotifyAuthService spotifyAuthService) {
        this.spotifyAuthService = spotifyAuthService;
        this.spotifyApi = new SpotifyApi.Builder().build();
    }

    /**
     * Get recently played tracks with configurable since timestamp and limit.
     * This improved version supports catchup operations after service failures.
     *
     * @param since Optional timestamp to fetch tracks played after this time
     * @param limit Maximum number of tracks to fetch (default is 50)
     * @return List of play history items
     */
    public List<PlayHistory> getRecentlyPlayed(Instant since, Integer limit) {
        try {
            // Update Spotify API instance with the latest access token
            spotifyApi.setAccessToken(spotifyAuthService.getAccessToken());

            GetCurrentUsersRecentlyPlayedTracksRequest.Builder requestBuilder =
                    spotifyApi.getCurrentUsersRecentlyPlayedTracks()
                            .limit(limit != null ? limit : DEFAULT_LIMIT);

            // Add after parameter if since timestamp is provided
            if (since != null) {
                Date sinceDate = Date.from(since);
                requestBuilder.after(sinceDate);
                log.info("Fetching play history after: {}", since);
            }

            GetCurrentUsersRecentlyPlayedTracksRequest request = requestBuilder.build();
            PlayHistory[] items = request.execute().getItems();

            if (items.length > 0) {
                log.info("Retrieved {} tracks from Spotify API", items.length);
                return Arrays.asList(items);
            } else {
                log.info("No new tracks found since {}", since);
                return Collections.emptyList();
            }

        } catch (SpotifyWebApiException e) {
            log.error("Spotify API error: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to fetch recently played tracks", e);
        } catch (IOException e) {
            log.error("IO error while fetching data: {}", e.getMessage(), e);
            throw new RuntimeException("Network error while fetching tracks", e);
        } catch (ParseException e) {
            log.error("Parse error: {}", e.getMessage(), e);
            throw new RuntimeException("Error parsing Spotify API response", e);
        }
    }

    /**
     * Convenience method for backward compatibility.
     * Gets the most recent tracks with no timestamp filter.
     */
    public List<PlayHistory> getRecentlyPlayed() {
        return getRecentlyPlayed(null, DEFAULT_LIMIT);
    }
}