package xyz.mej.apps.core.validator;

import xyz.mej.apps.dto.PlayHistoryDTO;
import xyz.mej.apps.dto.ValidationResult;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * Validator for PlayHistoryDTO objects.
 * Ensures that all required fields are present and properly formatted.
 */
public class PlayHistoryValidator {
    private static final Pattern SPOTIFY_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9]{22}$");
    private static final Pattern SPOTIFY_URI_PATTERN = Pattern.compile("^spotify:[a-z]+:[a-zA-Z0-9]{22}$");

    /**
     * Validates a PlayHistoryDTO object.
     * 
     * @param dto The DTO to validate
     * @return A ValidationResult containing any validation errors
     */
    public static ValidationResult validate(PlayHistoryDTO dto) {
        ValidationResult result = new ValidationResult();

        // Track validation
        validateSpotifyId(dto.getTrackId(), "trackId", result);
        validateSpotifyUri(dto.getTrackUri(), "trackUri", result);
        validateRequired(dto.getTrackName(), "trackName", result);

        // Album validation
        validateSpotifyId(dto.getAlbumId(), "albumId", result);
        validateSpotifyUri(dto.getAlbumUri(), "albumUri", result);
        validateRequired(dto.getAlbumName(), "albumName", result);

        // Artists validation
        if (dto.getArtists() == null || dto.getArtists().isEmpty()) {
            result.addError("artists", "At least one artist is required");
        } else {
            for (int i = 0; i < dto.getArtists().size(); i++) {
                PlayHistoryDTO.ArtistInfo artist = dto.getArtists().get(i);
                validateSpotifyId(artist.getId(), "artists[" + i + "].id", result);
                validateSpotifyUri(artist.getUri(), "artists[" + i + "].uri", result);
                validateRequired(artist.getName(), "artists[" + i + "].name", result);
            }
        }

        // Play event validation
        validateTimestamp(dto.getPlayedAt(), result);

        return result;
    }

    private static void validateSpotifyId(String id, String field, ValidationResult result) {
        if (id == null || !SPOTIFY_ID_PATTERN.matcher(id).matches()) {
            result.addError(field, "Invalid Spotify ID format");
        }
    }

    private static void validateSpotifyUri(String uri, String field, ValidationResult result) {
        if (uri == null || !SPOTIFY_URI_PATTERN.matcher(uri).matches()) {
            result.addError(field, "Invalid Spotify URI format");
        }
    }

    private static void validateRequired(String value, String field, ValidationResult result) {
        if (value == null || value.trim().isEmpty()) {
            result.addError(field, field + " is required");
        }
    }

    private static void validateTimestamp(String timestamp, ValidationResult result) {
        if (timestamp == null) {
            result.addError("playedAt", "Timestamp is required");
            return;
        }
        try {
            Instant.parse(timestamp);
        } catch (DateTimeParseException e) {
            result.addError("playedAt", "Invalid ISO-8601 timestamp");
        }
    }
}