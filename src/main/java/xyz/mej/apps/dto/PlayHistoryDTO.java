package xyz.mej.apps.dto;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Data Transfer Object representing a play history item from Spotify.
 * Used to transfer data between the Spotify API and the application.
 */
public class PlayHistoryDTO {
    // Track Information
    private String trackId;           // Spotify track ID
    private String trackUri;          // Spotify track URI
    private String trackName;
    private Integer durationMs;
    private String isrc;              // International Standard Recording Code
    private List<ArtistInfo> artists = new ArrayList<>(); // Support multiple artists

    // Album Information
    private String albumId;           // Spotify album ID
    private String albumUri;          // Spotify album URI
    private String albumName;
    private String albumReleaseDate;

    // Play Event Information
    private String playedAt;          // ISO-8601 timestamp
    private String contextUri;        // Where the track was played from (playlist, album, etc)
    private String deviceId;          // Device used for playback
    private String source = "spotify";

    // Additional metadata for extensibility
    private Map<String, Object> metadata = new HashMap<>();

    // Nested class for artist information
    public static class ArtistInfo {
        private String id;     // Spotify artist ID
        private String uri;    // Spotify artist URI
        private String name;

        public ArtistInfo() {}

        public ArtistInfo(String id, String uri, String name) {
            this.id = id;
            this.uri = uri;
            this.name = name;
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getUri() {
            return uri;
        }

        public void setUri(String uri) {
            this.uri = uri;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return "ArtistInfo{" +
                    "id='" + id + '\'' +
                    ", uri='" + uri + '\'' +
                    ", name='" + name + '\'' +
                    '}';
        }
    }

    // Constructors
    public PlayHistoryDTO() {}

    // Getters and Setters
    public String getTrackId() {
        return trackId;
    }

    public void setTrackId(String trackId) {
        this.trackId = trackId;
    }

    public String getTrackUri() {
        return trackUri;
    }

    public void setTrackUri(String trackUri) {
        this.trackUri = trackUri;
    }

    public String getTrackName() {
        return trackName;
    }

    public void setTrackName(String trackName) {
        this.trackName = trackName;
    }

    public Integer getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Integer durationMs) {
        this.durationMs = durationMs;
    }

    public String getIsrc() {
        return isrc;
    }

    public void setIsrc(String isrc) {
        this.isrc = isrc;
    }

    public List<ArtistInfo> getArtists() {
        return artists;
    }

    public void setArtists(List<ArtistInfo> artists) {
        this.artists = artists != null ? artists : new ArrayList<>();
    }

    public String getAlbumId() {
        return albumId;
    }

    public void setAlbumId(String albumId) {
        this.albumId = albumId;
    }

    public String getAlbumUri() {
        return albumUri;
    }

    public void setAlbumUri(String albumUri) {
        this.albumUri = albumUri;
    }

    public String getAlbumName() {
        return albumName;
    }

    public void setAlbumName(String albumName) {
        this.albumName = albumName;
    }

    public String getAlbumReleaseDate() {
        return albumReleaseDate;
    }

    public void setAlbumReleaseDate(String albumReleaseDate) {
        this.albumReleaseDate = albumReleaseDate;
    }

    public String getPlayedAt() {
        return playedAt;
    }

    public void setPlayedAt(String playedAt) {
        this.playedAt = playedAt;
    }

    public String getContextUri() {
        return contextUri;
    }

    public void setContextUri(String contextUri) {
        this.contextUri = contextUri;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata != null ? metadata : new HashMap<>();
    }

    public void addMetadata(String key, Object value) {
        if (key != null && value != null) {
            this.metadata.put(key, value);
        }
    }

    @Override
    public String toString() {
        return "PlayHistoryDTO{" +
                "trackId='" + trackId + '\'' +
                ", trackUri='" + trackUri + '\'' +
                ", trackName='" + trackName + '\'' +
                ", durationMs=" + durationMs +
                ", isrc='" + isrc + '\'' +
                ", artists=" + artists +
                ", albumId='" + albumId + '\'' +
                ", albumUri='" + albumUri + '\'' +
                ", albumName='" + albumName + '\'' +
                ", albumReleaseDate='" + albumReleaseDate + '\'' +
                ", playedAt='" + playedAt + '\'' +
                ", contextUri='" + contextUri + '\'' +
                ", deviceId='" + deviceId + '\'' +
                ", source='" + source + '\'' +
                ", metadata=" + metadata +
                '}';
    }
}