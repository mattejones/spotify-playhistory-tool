package xyz.mej.apps.job;

import jakarta.inject.Inject;
import io.micronaut.scheduling.annotation.Scheduled;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import se.michaelthelin.spotify.model_objects.specification.PlayHistory;
import xyz.mej.apps.service.PlayHistoryProcessor;
import xyz.mej.apps.service.PlayHistoryService;
import xyz.mej.apps.service.PlayHistoryTracker;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;

/**
 * Scheduled job that periodically collects play history from Spotify.
 * Supports both normal operation and catchup modes when the system falls behind.
 */
@Singleton
public class CollectHistoryJob {
    private static final Logger log = LoggerFactory.getLogger(CollectHistoryJob.class);

    private static final int NORMAL_BATCH_SIZE = 50;
    private static final int CATCHUP_BATCH_SIZE = 50;
    private static final int CATCHUP_THRESHOLD_MINUTES = 120; // 2 hours
    private static final int MAX_CATCHUP_WINDOW_DAYS = 7; // Maximum lookback period

    private final PlayHistoryService playHistoryService;
    private final PlayHistoryProcessor processor;
    private final PlayHistoryTracker tracker;

    @Inject
    public CollectHistoryJob(
            PlayHistoryService playHistoryService,
            PlayHistoryProcessor processor,
            PlayHistoryTracker tracker) {
        this.playHistoryService = playHistoryService;
        this.processor = processor;
        this.tracker = tracker;
    }

    /**
     * Scheduled method that runs every 5 minutes to collect and process Spotify play history.
     * Determines whether to run in normal or catchup mode based on the current processing lag.
     */
    @Scheduled(fixedDelay = "5m")
    void collectHistory() {
        log.info("Starting Spotify Play History Collection");

        try {
            if (tracker.needsCatchupMode(CATCHUP_THRESHOLD_MINUTES)) {
                performCatchupCollection();
            } else {
                performNormalCollection();
            }
        } catch (Exception e) {
            log.error("Error collecting history", e);
        }
    }

    /**
     * Normal collection mode - fetches recent play history since the last processed timestamp.
     */
    private void performNormalCollection() {
        Instant since = tracker.getNextFetchTimestamp();
        log.info("Normal collection: fetching tracks since {} (includes overlap window)", since);

        List<PlayHistory> recentlyPlayed = playHistoryService.getRecentlyPlayed(since, NORMAL_BATCH_SIZE);
        log.info("Fetched {} tracks from Spotify API (duplicates will be skipped)", recentlyPlayed.size());
        processHistoryItems(recentlyPlayed);
    }

    /**
     * Catchup collection mode - activated when the system has fallen behind.
     * Fetches larger chunks of data to catch up with real-time.
     */
    private void performCatchupCollection() {
        Instant since = tracker.getNextFetchTimestamp();

        // Enforce maximum window size for catchup to prevent excessive API calls
        Instant earliestAllowed = Instant.now().minus(MAX_CATCHUP_WINDOW_DAYS, ChronoUnit.DAYS);
        if (since.isBefore(earliestAllowed)) {
            log.warn("Catchup window exceeds maximum lookback period. Limiting to {} days ago.",
                    MAX_CATCHUP_WINDOW_DAYS);
            since = earliestAllowed;
        }

        log.info("CATCHUP MODE ACTIVATED: fetching tracks since {}", since);

        List<PlayHistory> catchupItems = playHistoryService.getRecentlyPlayed(since, CATCHUP_BATCH_SIZE);
        log.info("Fetched {} tracks from Spotify API (duplicates will be skipped)", catchupItems.size());
        processHistoryItems(catchupItems);

        // Check if we need to continue in catchup mode
        OptionalLong remainingLag = tracker.calculateProcessingLagMinutes();
        if (remainingLag.isPresent() && remainingLag.getAsLong() > CATCHUP_THRESHOLD_MINUTES) {
            log.info("Catchup continues: still {} minutes behind", remainingLag.getAsLong());
        } else {
            log.info("Catchup complete: returning to normal operation mode");
        }
    }

    private void processHistoryItems(List<PlayHistory> items) {
        if (items.isEmpty()) {
            log.info("No tracks to process");
            return;
        }

        items.sort(Comparator.comparing(PlayHistory::getPlayedAt));

        int submitted = 0;
        Instant latestTimestamp = null;

        for (PlayHistory item : items) {
            try {
                processor.processPlayHistory(item);
                submitted++;
                Instant playedAt = item.getPlayedAt().toInstant();
                if (latestTimestamp == null || playedAt.isAfter(latestTimestamp)) {
                    latestTimestamp = playedAt;
                }
            } catch (Exception e) {
                log.error("Error processing track {}: {}", item.getTrack().getName(), e.getMessage(), e);
            }
        }

        processor.flush();

        if (latestTimestamp != null) {
            tracker.updateLastProcessedTimestamp(latestTimestamp, submitted);
        }
    }
}