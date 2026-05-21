package xyz.mej.apps.service;

import io.micronaut.context.annotation.Value;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.OptionalLong;

@Singleton
public class PlayHistoryTracker {
    private static final Logger log = LoggerFactory.getLogger(PlayHistoryTracker.class);

    private final DatabaseService databaseService;
    private final int overlapMinutes;

    @Inject
    public PlayHistoryTracker(
            DatabaseService databaseService,
            @Value("${spotify.collector.overlap-minutes:15}") int overlapMinutes) {
        this.databaseService = databaseService;
        this.overlapMinutes = overlapMinutes;
    }

    /**
     * Retrieves the timestamp to use for the next fetch operation.
     * Includes an overlap window to ensure resilience against failures.
     *
     * @return The timestamp to use for fetching play history since
     */
    public Instant getNextFetchTimestamp() {
        Optional<Instant> lastProcessedTime = databaseService.getLastProcessedTimestamp();

        if (lastProcessedTime.isPresent()) {
            Instant windowStart = lastProcessedTime.get().minus(overlapMinutes, ChronoUnit.MINUTES);
            log.debug("Fetch window starts at {} ({}min overlap applied)", windowStart, overlapMinutes);
            return windowStart;
        } else {
            // If no records have been processed, start with a reasonable default (24 hours ago)
            Instant defaultStart = Instant.now().minus(24, ChronoUnit.HOURS);
            log.info("No previous processing state found, starting with default window from {}", defaultStart);
            return defaultStart;
        }
    }

    /**
     * Updates the last processed timestamp after a successful processing operation.
     *
     * @param timestamp The timestamp to record as the last successfully processed
     * @param processedCount Number of records processed
     */
    public void updateLastProcessedTimestamp(Instant timestamp, int processedCount) {
        databaseService.updateLastProcessedTimestamp(timestamp, processedCount);
        log.info("Updated last processed timestamp to: {} (processed {} items)", timestamp, processedCount);
    }

    /**
     * Calculates the lag between now and the last processed record.
     *
     * @return minutes behind real-time, or empty if no records have been processed yet
     */
    public OptionalLong calculateProcessingLagMinutes() {
        return databaseService.getLastProcessedTimestamp()
                .map(last -> OptionalLong.of(ChronoUnit.MINUTES.between(last, Instant.now())))
                .orElse(OptionalLong.empty());
    }

    /**
     * Determines if the system needs to enter catchup mode based on lag time.
     *
     * @param thresholdMinutes The threshold in minutes after which catchup mode is needed
     * @return true if catchup mode is needed, false otherwise
     */
    public boolean needsCatchupMode(int thresholdMinutes) {
        OptionalLong lag = calculateProcessingLagMinutes();
        if (lag.isPresent() && lag.getAsLong() > thresholdMinutes) {
            log.warn("System is {}min behind real-time - activating catchup mode", lag.getAsLong());
            return true;
        }
        return false;
    }
}