package server;

import client.BlackjackConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import static org.junit.jupiter.api.Assertions.*;

class TableConnectionTest {
    @TempDir Path directory;

    @Test void sharesSeatsRejectsFourthAndReleasesOnQuit() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        try (var server = new BlackjackServer(0, directory.resolve("stats.properties"))) {
            var running = executor.submit(() -> { server.startServer(); return null; });
            try (var first = new BlackjackConnection("localhost", server.getPort());
                 var second = new BlackjackConnection("localhost", server.getPort());
                 var third = new BlackjackConnection("localhost", server.getPort());
                 var fourth = new BlackjackConnection("localhost", server.getPort())) {
                assertTrue(first.send("TABLE").startsWith("Invalid action:"));
                assertEquals("Seat: 1; Players: [1]", first.send("JOIN"));
                assertEquals("Seat: 1; Players: [1]", first.send("JOIN"));
                second.send("JOIN");
                third.send("JOIN");
                assertEquals("Seat: 1; Players: [1, 2, 3]", first.send("TABLE"));
                assertTrue(fourth.send("JOIN").startsWith("Invalid action:"));
                assertTrue(first.send("START").startsWith("Invalid action:"));
                assertTrue(first.send("STATS").startsWith("Games:"));
                third.send("QUIT");
                String response = "";
                long deadline = System.nanoTime() + 2_000_000_000L;
                while (System.nanoTime() < deadline) {
                    response = fourth.send("JOIN");
                    if (response.startsWith("Seat:")) break;
                }
                assertEquals("Seat: 4; Players: [1, 2, 4]", response);
            }
            server.close();
            running.get();
        } finally { executor.shutdownNow(); }
    }
}
