package xyz.mej.apps.repository;

import io.micronaut.context.event.StartupEvent;
import io.micronaut.data.connection.annotation.Connectable;
import io.micronaut.runtime.event.annotation.EventListener;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.Optional;

@Singleton
public class SQLiteTokenRepository implements TokenRepository {
    private static final Logger log = LoggerFactory.getLogger(SQLiteTokenRepository.class);

    private static final String SCHEMA_SQL = """
        CREATE TABLE IF NOT EXISTS spotify_tokens (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            access_token TEXT NOT NULL,
            refresh_token TEXT,
            expires_at TEXT NOT NULL,
            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
        )
    """;

    @Inject
    private final DataSource dataSource;

    public SQLiteTokenRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @EventListener
    @Connectable
    public void onStartup(StartupEvent event) {
        initTable();
    }

    @Connectable
    public void initTable() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(SCHEMA_SQL);
            log.info("Token table initialized successfully");
        } catch (SQLException e) {
            log.error("Failed to initialize token table", e);
            throw new RuntimeException("Failed to initialize token table", e);
        }
    }

    @Override
    @Connectable
    public void saveToken(SpotifyToken token) {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (Statement del = conn.createStatement()) {
                    del.executeUpdate("DELETE FROM spotify_tokens");
                }
                String insertSql = "INSERT INTO spotify_tokens (access_token, refresh_token, expires_at) VALUES (?, ?, ?)";
                try (var stmt = conn.prepareStatement(insertSql)) {
                    stmt.setString(1, token.getAccessToken());
                    stmt.setString(2, token.getRefreshToken());
                    stmt.setString(3, token.getExpiresAt().toString());
                    stmt.executeUpdate();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            log.error("Failed to save token", e);
            throw new RuntimeException("Failed to save token", e);
        }
    }

    @Override
    @Connectable
    public Optional<SpotifyToken> getLatestToken() {
        String sql = "SELECT access_token, refresh_token, expires_at FROM spotify_tokens ORDER BY id DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             var stmt = conn.createStatement();
             var rs = stmt.executeQuery(sql)) {
            if (rs.next()) {
                return Optional.of(new SpotifyToken(
                        rs.getString("access_token"),
                        rs.getString("refresh_token"),
                        LocalDateTime.parse(rs.getString("expires_at"))
                ));
            }
            return Optional.empty();
        } catch (SQLException e) {
            log.error("Failed to retrieve the latest token", e);
            throw new RuntimeException("Failed to retrieve the latest token", e);
        }
    }
}
