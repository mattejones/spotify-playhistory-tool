package xyz.mej.apps;

import io.micronaut.runtime.Micronaut;

/**
 * Main application class for the Spotify History Collector application.
 * This application collects play history from Spotify and stores it in a local database.
 */
public class Application {
    /**
     * Application entry point.
     * 
     * @param args Command line arguments
     */
    public static void main(String[] args) {
        Micronaut.run(Application.class, args);
    }
}
