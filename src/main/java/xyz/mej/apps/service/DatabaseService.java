package xyz.mej.apps.service;

import javax.sql.DataSource;
import java.sql.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

import io.micronaut.context.event.StartupEvent;
import io.micronaut.data.connection.annotation.Connectable;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.micronaut.runtime.event.annotation.EventListener;
import xyz.mej.apps.dto.PlayHistoryDTO;

/**
 * Service responsible for all database operations.
 * Handles schema initialization, data persistence, and state tracking.
 */
@Singleton
public class DatabaseService {
    private final DataSource dataSource;
    private static final Logger log = LoggerFactory.getLogger(DatabaseService.class);

    private static final String SCHEMA_SQL = """
    CREATE TABLE IF NOT EXISTS artists (
        id INTEGER PRIMARY KEY,
        spotify_id TEXT NOT NULL UNIQUE,
        name TEXT NOT NULL
    );
    CREATE TABLE IF NOT EXISTS albums (
        id INTEGER PRIMARY KEY,
        spotify_id TEXT NOT NULL UNIQUE,
        name TEXT NOT NULL,
        release_date TEXT
    );
    CREATE TABLE IF NOT EXISTS tracks (
        id INTEGER PRIMARY KEY,
        spotify_id TEXT NOT NULL UNIQUE,
        name TEXT NOT NULL,
        duration_ms INTEGER,
        album_id INTEGER,
        FOREIGN KEY(album_id) REFERENCES albums(id)
    );
    CREATE TABLE IF NOT EXISTS track_artists (
        track_id INTEGER,
        artist_id INTEGER,
        artist_order INTEGER NOT NULL,
        PRIMARY KEY(track_id, artist_id),
        FOREIGN KEY(track_id) REFERENCES tracks(id),
        FOREIGN KEY(artist_id) REFERENCES artists(id)
    );
    CREATE TABLE IF NOT EXISTS play_history (
        id INTEGER PRIMARY KEY,
        track_id INTEGER,
        played_at TEXT NOT NULL,
        context_uri TEXT,
        UNIQUE(track_id, played_at, context_uri),
        FOREIGN KEY(track_id) REFERENCES tracks(id)
    );
    
    -- New table for tracking processing state
    CREATE TABLE IF NOT EXISTS processing_state (
        state_key TEXT PRIMARY KEY,
        last_updated TEXT NOT NULL,
        records_processed INTEGER DEFAULT 0,
        last_batch_size INTEGER DEFAULT 0,
        last_error_message TEXT,
        last_error_time TEXT,
        created_at TEXT DEFAULT CURRENT_TIMESTAMP,
        updated_at TEXT DEFAULT CURRENT_TIMESTAMP
    );
    """;

    @Inject
    public DatabaseService(@Named("default") DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @EventListener
    @Connectable
    public void onStartup(StartupEvent event) {
        initSchema();
    }

    @Connectable
    public void initSchema() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(SCHEMA_SQL);
            log.info("Schema initialized");

            // Initialize processing state if it doesn't exist
            ensureProcessingStateExists(conn);
        } catch (SQLException e) {
            log.error("Database initialization failed", e);
            throw new RuntimeException(e);
        }
    }


    /**
     * Gets the timestamp of the most recently processed play history.
     * This is used to determine where to resume fetching from the Spotify API.
     */
    @Connectable
    public Optional<Instant> getLastProcessedTimestamp() {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT last_updated FROM processing_state WHERE state_key = 'play_history'")) {

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next() && rs.getString(1) != null) {
                    String timestampStr = rs.getString(1);

                    // Handle different timestamp formats
                    try {
                        // Try parsing as ISO-8601 format first
                        return Optional.of(Instant.parse(timestampStr));
                    } catch (DateTimeParseException e) {
                        // If that fails, try parsing as local datetime format
                        try {
                            // Parse as SQLite datetime format (YYYY-MM-DD HH:MM:SS)
                            LocalDateTime localDateTime = LocalDateTime.parse(
                                    timestampStr,
                                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                            );
                            // Convert to Instant assuming UTC time zone
                            return Optional.of(localDateTime.toInstant(ZoneOffset.UTC));
                        } catch (DateTimeParseException innerE) {
                            log.error("Unable to parse timestamp: {}", timestampStr, innerE);
                            throw innerE;
                        }
                    }
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            log.error("Error retrieving last processed timestamp", e);
            return Optional.empty();
        }
    }

    /**
     * Updates the timestamp of the most recently processed play history.
     */
    @Connectable
    public void updateLastProcessedTimestamp(Instant timestamp, int processedCount) {
        try (Connection conn = dataSource.getConnection()) {
            // Format timestamp as ISO-8601 string for consistent storage
            String formattedTimestamp = timestamp.toString();

            String updateSql = """
            UPDATE processing_state 
            SET last_updated = ?, 
                records_processed = records_processed + ?, 
                last_batch_size = ?,
                updated_at = CURRENT_TIMESTAMP
            WHERE state_key = 'play_history'
        """;

            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setString(1, formattedTimestamp);
                ps.setInt(2, processedCount);
                ps.setInt(3, processedCount);
                int updated = ps.executeUpdate();

                if (updated == 0) {
                    log.warn("Failed to update processing state - record not found. Reinitializing...");
                    ensureProcessingStateExists(conn);
                }
            }
        } catch (SQLException e) {
            log.error("Error updating last processed timestamp", e);
            throw new RuntimeException("Failed to update processing state", e);
        }
    }

    /**
     * Ensures the processing state record exists with a valid timestamp.
     */
    private void ensureProcessingStateExists(Connection conn) throws SQLException {
        // Format current timestamp minus 24 hours in ISO-8601 format
        String initialTimestamp = Instant.now().minus(24, ChronoUnit.HOURS).toString();

        String insertSql = "INSERT OR IGNORE INTO processing_state (state_key, last_updated) VALUES (?, ?)";
        try (PreparedStatement insertPs = conn.prepareStatement(insertSql)) {
            insertPs.setString(1, "play_history");
            insertPs.setString(2, initialTimestamp);
            insertPs.executeUpdate();
            log.info("Initialized processing state for play_history with timestamp {}", initialTimestamp);
        }
    }

    /**
     * Checks if a play history entry already exists to avoid duplicates.
     */
    @Connectable
    public boolean playHistoryExists(String spotifyTrackId, String playedAt) {
        try (Connection conn = dataSource.getConnection()) {
            // First get the internal track ID
            int trackId = getTrackIdFromSpotifyId(conn, spotifyTrackId);
            if (trackId == -1) {
                // Track doesn't exist yet, so play history can't exist
                return false;
            }

            // Now check for play history
            String sql = "SELECT 1 FROM play_history WHERE track_id = ? AND played_at = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, trackId);
                ps.setString(2, playedAt);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        } catch (SQLException e) {
            log.error("Error checking play history existence", e);
            return false; // Assume it doesn't exist on error to allow retry
        }
    }

    private int getTrackIdFromSpotifyId(Connection conn, String spotifyId) throws SQLException {
        String sql = "SELECT id FROM tracks WHERE spotify_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, spotifyId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                return -1; // Not found
            }
        }
    }

    /**
     * Processes a batch of play history DTOs.
     * Handles all database operations in a single transaction.
     *
     * @param batch The batch of DTOs to process
     */
    @Connectable
    public void processPlayHistoryBatch(List<PlayHistoryDTO> batch) {
        int processedCount = 0;
        Instant latestTimestamp = null;

        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                for (PlayHistoryDTO dto : batch) {
                    // Skip if already exists (prevents duplicates)
                    if (playHistoryExists(dto.getTrackId(), dto.getPlayedAt())) {
                        log.debug("Skipping duplicate play history: {} at {}",
                                dto.getTrackName(), dto.getPlayedAt());
                        continue;
                    }

                    Integer albumId = upsertAlbum(conn, dto.getAlbumId(), dto.getAlbumName(), dto.getAlbumReleaseDate());
                    Integer trackId = upsertTrack(conn, dto, albumId);

                    for (PlayHistoryDTO.ArtistInfo artist : dto.getArtists()) {
                        Integer artistId = upsertArtist(conn, artist.getId(), artist.getName());
                        upsertTrackArtist(conn, trackId, artistId);
                    }

                    insertPlayHistory(conn, trackId, dto.getPlayedAt(), dto.getContextUri());
                    processedCount++;

                    // Track the latest timestamp for progress tracking
                    Instant currentTimestamp = Instant.parse(dto.getPlayedAt());
                    if (latestTimestamp == null || currentTimestamp.isAfter(latestTimestamp)) {
                        latestTimestamp = currentTimestamp;
                    }
                }
                conn.commit();

                // Update processing state if we processed anything
                if (processedCount > 0 && latestTimestamp != null) {
                    updateLastProcessedTimestamp(latestTimestamp, processedCount);
                }

                log.info("Processed {} new play history items out of {} in batch",
                        processedCount, batch.size());

            } catch (Exception e) {
                conn.rollback();
                log.error("Batch processing failed: {}", e.getMessage(), e);
                throw new RuntimeException("Batch processing failed", e);
            }
        } catch (SQLException e) {
            log.error("Database connection failed: {}", e.getMessage(), e);
            throw new RuntimeException("Database connection failed", e);
        }
    }

    private int upsertArtist(Connection conn, String spotifyId, String name) throws SQLException {
        String selectSql = "SELECT id FROM artists WHERE spotify_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setString(1, spotifyId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        String insertSql = "INSERT INTO artists (spotify_id, name) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, spotifyId);
            ps.setString(2, name);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("Failed to upsert artist: " + spotifyId);
    }

    private int upsertAlbum(Connection conn, String spotifyId, String name, String releaseDate) throws SQLException {
        String selectSql = "SELECT id FROM albums WHERE spotify_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setString(1, spotifyId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        String insertSql = "INSERT INTO albums (spotify_id, name, release_date) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, spotifyId);
            ps.setString(2, name);
            ps.setString(3, releaseDate);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("Failed to upsert album: " + spotifyId);
    }

    private int upsertTrack(Connection conn, PlayHistoryDTO dto, Integer albumId) throws SQLException {
        String selectSql = "SELECT id FROM tracks WHERE spotify_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setString(1, dto.getTrackId());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        String insertSql = "INSERT INTO tracks (spotify_id, name, duration_ms, album_id) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, dto.getTrackId());
            ps.setString(2, dto.getTrackName());
            ps.setInt(3, dto.getDurationMs());
            ps.setInt(4, albumId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }

        throw new SQLException("Failed to upsert track: " + dto.getTrackId());
    }

    private void upsertTrackArtist(Connection conn, int trackId, int artistId) throws SQLException {
        String sql = "INSERT OR IGNORE INTO track_artists (track_id, artist_id, artist_order) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, trackId);
            ps.setInt(2, artistId);
            ps.setInt(3, 1); // Default order for now
            ps.executeUpdate();
        }
    }

    private void insertPlayHistory(Connection conn, int trackId, String playedAt, String contextUri) throws SQLException {
        String sql = "INSERT OR IGNORE INTO play_history (track_id, played_at, context_uri) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, trackId);
            ps.setString(2, playedAt);
            ps.setString(3, contextUri);
            ps.executeUpdate();
        }
    }
}