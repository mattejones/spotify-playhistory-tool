package xyz.mej.apps.service;

import jakarta.inject.Inject;
import se.michaelthelin.spotify.model_objects.specification.*;
import xyz.mej.apps.dto.PlayHistoryDTO;
import xyz.mej.apps.dto.ValidationResult;
import xyz.mej.apps.core.validator.PlayHistoryValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.inject.Singleton;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Collectors;

/**
 * Service responsible for processing play history items from Spotify.
 * Handles mapping, validation, and batch processing of play history data.
 */
@Singleton
public class PlayHistoryProcessor {
    private final DatabaseService databaseService;
    private final Queue<PlayHistoryDTO> processingQueue = new ConcurrentLinkedQueue<>();
    private static final Logger log = LoggerFactory.getLogger(PlayHistoryProcessor.class);
    private static final int BATCH_SIZE = 20;

    @Inject
    public PlayHistoryProcessor(DatabaseService databaseService) {
        this.databaseService = databaseService;
    }

    /**
     * Process a play history item from Spotify.
     * Maps it to a DTO, validates it, and adds it to the processing queue.
     * Triggers batch processing when the queue reaches the batch size threshold.
     *
     * @param spotifyPlayHistory The play history item from Spotify API
     */
    public void processPlayHistory(PlayHistory spotifyPlayHistory) {
        PlayHistoryDTO dto = mapToDTO(spotifyPlayHistory);

        ValidationResult validationResult = PlayHistoryValidator.validate(dto);
        if (!validationResult.isValid()) {
            log.error("Invalid play history data: {}", validationResult.getErrors());
            return;
        }

        processingQueue.offer(dto);

        if (processingQueue.size() >= BATCH_SIZE) {
            processBatch();
        }
    }

    /**
     * Maps a Spotify PlayHistory object to our internal DTO model.
     *
     * @param spotifyPlayHistory The play history item from Spotify API
     * @return The mapped DTO
     */
    private PlayHistoryDTO mapToDTO(PlayHistory spotifyPlayHistory) {
        Track track = spotifyPlayHistory.getTrack();
        AlbumSimplified album = track.getAlbum();
        Context context = spotifyPlayHistory.getContext();

        PlayHistoryDTO dto = new PlayHistoryDTO();

        // Track Information
        dto.setTrackId(track.getId());
        dto.setTrackUri(track.getUri());
        dto.setTrackName(track.getName());
        dto.setDurationMs(track.getDurationMs());

        // Handle external IDs (including ISRC)
        Map<String, String> externalIds = track.getExternalIds().getExternalIds();
        if (externalIds != null && externalIds.containsKey("isrc")) {
            dto.setIsrc(externalIds.get("isrc"));
            externalIds.forEach((key, value) ->
                    dto.addMetadata("external_id_" + key, value));
        }

        // Artist Information
        if (track.getArtists() != null) {
            dto.setArtists(Arrays.stream(track.getArtists())
                    .filter(Objects::nonNull)
                    .map(artist -> new PlayHistoryDTO.ArtistInfo(
                            artist.getId(),
                            artist.getUri(),
                            artist.getName()))
                    .collect(Collectors.toList()));
        }

        // Album Information
        if (album != null) {
            dto.setAlbumId(album.getId());
            dto.setAlbumUri(album.getUri());
            dto.setAlbumName(album.getName());
            dto.setAlbumReleaseDate(album.getReleaseDate());
        }

        // Play Event Information
        if (spotifyPlayHistory.getPlayedAt() != null) {
            dto.setPlayedAt(spotifyPlayHistory.getPlayedAt().toInstant().toString());
        }

        if (context != null) {
            dto.setContextUri(context.getUri());
            dto.addMetadata("context_type", context.getType());
        }

        // Additional metadata
        dto.addMetadata("popularity", track.getPopularity());
        if (album != null) {
            dto.addMetadata("album_type", album.getAlbumType().toString());
        }

        if (track.getIsExplicit()) {
            dto.addMetadata("explicit", true);
        }

        return dto;
    }

    /**
     * Processes a batch of play history DTOs from the queue.
     * Sends the batch to the database service for storage.
     */
    public void flush() {
        if (!processingQueue.isEmpty()) {
            processBatch();
        }
    }

    private void processBatch() {
        List<PlayHistoryDTO> batch = new ArrayList<>();
        PlayHistoryDTO dto;
        while ((dto = processingQueue.poll()) != null && batch.size() < BATCH_SIZE) {
            batch.add(dto);
        }

        if (!batch.isEmpty()) {
            try {
                databaseService.processPlayHistoryBatch(batch);
                log.info("Successfully processed batch of {} records", batch.size());
            } catch (Exception e) {
                log.error("Error processing batch", e);
                // Return failed items to queue for retry
                batch.forEach(processingQueue::offer);
            }
        }
    }
}