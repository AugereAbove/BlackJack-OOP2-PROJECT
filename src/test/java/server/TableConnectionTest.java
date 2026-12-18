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
                assertTrue(first.send("JOIN").startsWith("Seat: 1; Players: [1];"));
                assertTrue(first.send("JOIN").startsWith("Seat: 1; Players: [1];"));
                second.send("JOIN");
                third.send("JOIN");
                assertTrue(first.send("TABLE").startsWith("Seat: 1; Players: [1, 2, 3];"));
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
                assertTrue(response.startsWith("Seat: 4; Players: [1, 2, 4];"));
            }
            server.close();
            running.get();
        } finally { executor.shutdownNow(); }
    }
    @Test void playsSharedRoundAndPollingDoesNotSaveAgain() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        try (var server = new BlackjackServer(0, directory.resolve("round.properties"))) {
            var running = executor.submit(() -> { server.startServer(); return null; });
            try (var first = new BlackjackConnection("localhost", server.getPort());
                 var second = new BlackjackConnection("localhost", server.getPort());
                 var third = new BlackjackConnection("localhost", server.getPort())) {
                var clients = java.util.List.of(first, second, third);
                for (var client : clients) client.send("JOIN");
                assertTrue(first.send("READY").contains("Turn: -1"));
                second.send("READY");
                String state = third.send("READY");
                while (!state.contains("Turn: -1")) {
                    int start = state.indexOf("Turn: ") + 6;
                    int turn = Integer.parseInt(state.substring(start, state.indexOf(';', start)));
                    var active = clients.get(turn - 1);
                    var other = clients.get(turn % 3);
                    assertTrue(other.send("STAND").startsWith("Invalid action:"));
                    state = active.send("STAND");
                }
                assertFalse(state.contains("Result 1: null"));
                String stats = first.send("STATS");
                assertTrue(stats.startsWith("Games: 3;"));
                first.send("TABLE");
                second.send("TABLE");
                assertEquals(stats, third.send("STATS"));
                assertTrue(first.send("STAND").startsWith("Invalid action:"));
            }
            server.close();
            running.get();
        } finally { executor.shutdownNow(); }
    }}
