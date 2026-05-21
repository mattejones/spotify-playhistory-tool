package xyz.mej.apps.api;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.*;
import io.micronaut.serde.annotation.SerdeImport;
import se.michaelthelin.spotify.model_objects.specification.*;
import xyz.mej.apps.core.model.AppPlayHistory;
import xyz.mej.apps.service.PlayHistoryService;
import xyz.mej.apps.service.SpotifyAuthService;

import java.net.URI;

/**
 * Controller for Spotify-related HTTP endpoints.
 * Handles auth flow and history retrieval.
 */
@Controller("/api")
@SerdeImport(AppPlayHistory.class)
@SerdeImport(Track.class)
@SerdeImport(Album.class)
@SerdeImport(AlbumSimplified.class)
@SerdeImport(ExternalUrl.class)
@SerdeImport(ArtistSimplified.class)
@SerdeImport(Image.class)
@SerdeImport(ExternalId.class)
@SerdeImport(Context.class)
public class SpotifyController {
    private final SpotifyAuthService spotifyAuthService;
    private final PlayHistoryService playHistoryService;

    public SpotifyController(SpotifyAuthService spotifyAuthService, PlayHistoryService playHistoryService) {
        this.spotifyAuthService = spotifyAuthService;
        this.playHistoryService = playHistoryService;
    }

    /**
     * Initiates the OAuth login flow by redirecting to Spotify's authorization URL.
     * 
     * @return HTTP redirect to Spotify's auth page
     */
    @Get("/login")
    public HttpResponse<?> login() {
        // Redirect the user to Spotify's authorization URL
        String authUrl = spotifyAuthService.getAuthorizationUrl();
        return HttpResponse.redirect(URI.create(authUrl));
    }

    /**
     * Callback endpoint for Spotify OAuth flow.
     * Exchanges the authorization code for an access token.
     * 
     * @param code The authorization code from Spotify
     * @return HTTP redirect to history page
     */
    @Get("/callback")
    public HttpResponse<?> callback(@QueryValue String code) {
        // Handle the authorization code and exchange it for an access token
        spotifyAuthService.handleAuthorizationCode(code);
        return HttpResponse.redirect(URI.create("/api/history")); // Redirect user to history page
    }

    /**
     * Endpoint to retrieve the user's play history.
     * 
     * @return HTTP response with play history or error
     */
    @Get("/history")
    public HttpResponse<?> getHistory() {
        try {
            // Fetch the user's recently played tracks
           // List<AppPlayHistory> history = playHistoryService.getRecentlyPlayed();
            return HttpResponse.ok("ok");
        } catch (Exception e) {
            // If access token has expired, refresh it
            spotifyAuthService.refreshAccessToken();
            return HttpResponse.serverError("Failed to fetch history: Please try again.");
        }
    }
}