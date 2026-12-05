package client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import server.BlackjackServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class BlackjackConnectionTest {
    @TempDir Path directory;

    @Test
    void exchangesCommandsAndDetectsDisconnect() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        try (var server = new BlackjackServer(0, directory.resolve("stats.properties"))) {
            var running = executor.submit(() -> {
                try {
                    server.startServer();
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            try (var connection = new BlackjackConnection("127.0.0.1", server.getPort())) {
                assertTrue(connection.send("START").contains("Player:"));
                assertTrue(connection.send("STATS").startsWith("Games:"));
                assertEquals("Goodbye.", connection.send("QUIT"));
                assertThrows(IOException.class, () -> connection.send("STATS"));
            } finally {
                server.close();
            }
            running.get(2, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }
}
