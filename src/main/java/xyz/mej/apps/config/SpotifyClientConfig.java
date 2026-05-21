package xyz.mej.apps.config;

import io.micronaut.context.annotation.ConfigurationProperties;
import io.micronaut.context.annotation.Context;
import jakarta.validation.constraints.NotBlank;

@Context
@ConfigurationProperties("spotify.client")
public class SpotifyClientConfig {

    @NotBlank(message = "spotify.client.id must be set (env: SPOTIFY_CLIENT_ID)")
    private String id;

    @NotBlank(message = "spotify.client.secret must be set (env: SPOTIFY_CLIENT_SECRET)")
    private String secret;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getSecret() { return secret; }
    public void setSecret(String secret) { this.secret = secret; }
}
