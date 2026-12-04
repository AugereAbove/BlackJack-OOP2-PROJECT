package server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import storage.GameStats;
import storage.StatsStorage;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class BlackjackServerTest {
    @TempDir Path directory;
    @Test
    void handlesCommandsAndAcceptsAnotherClientAfterDisconnect() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (BlackjackServer server = new BlackjackServer(0, directory.resolve("stats.properties"))) {
            Future<?> running = executor.submit(() -> {
                try {
                    server.startServer();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            try {
                try (Socket client = new Socket("127.0.0.1", server.getPort());
                     BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    client.setSoTimeout(2000);
                    output.println("HIT");
                    assertTrue(input.readLine().startsWith("Invalid action:"));
                    output.println("invalid");
                    assertTrue(input.readLine().startsWith("Unknown command."));
                    output.println("START");
                    String state = input.readLine();
                    assertTrue(state.contains("Player:"));
                    assertTrue(state.contains("Dealer:"));
                    if (!state.contains("Result:")) {
                        assertTrue(state.contains("Enter HIT or STAND."));
                        output.println("HIT");
                        state = input.readLine();
                        assertTrue(state.contains("Player:"));
                        if (!state.contains("Result:")) {
                            output.println("STAND");
                            state = input.readLine();
                            assertTrue(state.contains("Result:"));
                        }
                    }
                    output.println("STAND");
                    assertTrue(input.readLine().startsWith("Invalid action:"));
                    output.println("START");
                    assertTrue(input.readLine().contains("Player:"));
                    output.println("quit");
                    assertEquals("Goodbye.", input.readLine());
                    assertNull(input.readLine());
                }
                try (Socket client = new Socket("127.0.0.1", server.getPort());
                     BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    client.setSoTimeout(2000);
                    output.println("QUIT");
                    assertEquals("Goodbye.", input.readLine());
                }
            } finally {
                server.close();
            }
            running.get(2, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }
    @Test
    void recordsFinishedRoundsOnceAndReloadsStats() throws Exception {
        Path path = directory.resolve("stats.properties");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (BlackjackServer server = new BlackjackServer(0, path)) {
            Future<?> running = executor.submit(() -> {
                try {
                    server.startServer();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            try (Socket client = new Socket("127.0.0.1", server.getPort());
                 BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                client.setSoTimeout(2000);
                output.println("STATS");
                assertTrue(input.readLine().startsWith("Games: 0;"));
                for (int round = 1; round <= 2; round++) {
                    output.println("START");
                    String response = input.readLine();
                    if (!response.contains("Result:")) {
                        output.println("STAND");
                        response = input.readLine();
                    }
                    assertTrue(response.contains("Result:"));
                    output.println("STATS");
                    assertTrue(input.readLine().startsWith("Games: " + round + ";"));
                    output.println("STAND");
                    assertTrue(input.readLine().startsWith("Invalid action:"));
                    output.println("STATS");
                    assertTrue(input.readLine().startsWith("Games: " + round + ";"));
                }
            } finally {
                server.close();
            }
            running.get(2, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        GameStats saved = new StatsStorage(path).loadStats();
        assertEquals(2, saved.gamesPlayed());
        ExecutorService restartExecutor = Executors.newSingleThreadExecutor();
        try (BlackjackServer restarted = new BlackjackServer(0, path)) {
            Future<?> running = restartExecutor.submit(() -> {
                try {
                    restarted.startServer();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            try (Socket client = new Socket("127.0.0.1", restarted.getPort());
                 BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                client.setSoTimeout(2000);
                output.println("STATS");
                assertTrue(input.readLine().startsWith("Games: 2;"));
            } finally {
                restarted.close();
            }
            running.get(2, TimeUnit.SECONDS);
        } finally {
            restartExecutor.shutdownNow();
        }
    }
    @Test
    void hidesDealerCardAndHandlesAbruptDisconnect() throws Exception {
        Path path = directory.resolve("stats.properties");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (BlackjackServer server = new BlackjackServer(0, path)) {
            Future<?> running = executor.submit(() -> {
                try {
                    server.startServer();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            try {
                boolean sawPlayerTurn = false;
                String statsBeforeDisconnect;
                try (Socket client = new Socket("127.0.0.1", server.getPort());
                     BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    client.setSoTimeout(2000);
                    for (int i = 0; i < 20 && !sawPlayerTurn; i++) {
                        output.println("START");
                        String response = input.readLine();
                        if (!response.contains("Result:")) {
                            String dealer = response.substring(response.indexOf("Dealer: [") + 9, response.indexOf("]; Enter"));
                            assertFalse(dealer.contains(","));
                            sawPlayerTurn = true;
                        }
                    }
                    assertTrue(sawPlayerTurn);
                    output.println("STATS");
                    statsBeforeDisconnect = input.readLine();
                }
                try (Socket client = new Socket("127.0.0.1", server.getPort());
                     BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    client.setSoTimeout(2000);
                    output.println("STATS");
                    assertEquals(statsBeforeDisconnect, input.readLine());
                }
            } finally {
                server.close();
            }
            running.get(2, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }
    @Test
    void reportsStorageFailureAndStopsNewRounds() throws Exception {
        Path path = directory.resolve("missing").resolve("stats.properties");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (BlackjackServer server = new BlackjackServer(0, path)) {
            Future<?> running = executor.submit(() -> {
                try {
                    server.startServer();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            try (Socket client = new Socket("127.0.0.1", server.getPort());
                 BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
                client.setSoTimeout(2000);
                output.println("START");
                String response = input.readLine();
                if (!response.contains("Result:")) {
                    output.println("STAND");
                    response = input.readLine();
                }
                assertTrue(response.contains("Result:"));
                assertTrue(response.contains("Statistics could not be saved"));
                assertFalse(response.contains("Enter START for another round"));
                output.println("START");
                assertTrue(input.readLine().contains("Statistics could not be saved"));
                output.println("STATS");
                assertTrue(input.readLine().startsWith("Games: 0;"));
                output.println("QUIT");
                assertEquals("Goodbye.", input.readLine());
            } finally {
                server.close();
            }
            running.get(2, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }
    @Test
    void rejectsInvalidStatsWithoutOverwritingThem() throws Exception {
        Path path = directory.resolve("stats.properties");
        String invalid = "games=bad\nwins=1\nlosses=0\npushes=0\n";
        Files.writeString(path, invalid);
        assertThrows(IOException.class, () -> new BlackjackServer(0, path));
        assertEquals(invalid, Files.readString(path));
    }
    @Test
    void twoClientsPlayBeforeEitherDisconnects() throws Exception {
        Path path = directory.resolve("two-clients.properties");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (BlackjackServer server = new BlackjackServer(0, path)) {
            Future<?> running = executor.submit(() -> {
                try {
                    server.startServer();
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            try (Socket first = new Socket("127.0.0.1", server.getPort());
                 Socket second = new Socket("127.0.0.1", server.getPort())) {
                first.setSoTimeout(2000);
                second.setSoTimeout(2000);
                BufferedReader firstInput = new BufferedReader(new InputStreamReader(first.getInputStream(), StandardCharsets.UTF_8));
                BufferedReader secondInput = new BufferedReader(new InputStreamReader(second.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter firstOutput = new PrintWriter(first.getOutputStream(), true, StandardCharsets.UTF_8);
                PrintWriter secondOutput = new PrintWriter(second.getOutputStream(), true, StandardCharsets.UTF_8);
                firstOutput.println("START");
                secondOutput.println("START");
                String firstState = firstInput.readLine();
                String secondState = secondInput.readLine();
                assertTrue(firstState.contains("Player:"));
                assertTrue(secondState.contains("Player:"));
                if (!firstState.contains("Result:")) firstOutput.println("STAND");
                if (!secondState.contains("Result:")) secondOutput.println("STAND");
                if (!firstState.contains("Result:")) assertTrue(firstInput.readLine().contains("Result:"));
                if (!secondState.contains("Result:")) assertTrue(secondInput.readLine().contains("Result:"));
                secondOutput.println("STATS");
                assertTrue(secondInput.readLine().startsWith("Games: 2;"));
                assertEquals(2, new StatsStorage(path).loadStats().gamesPlayed());
                server.close();
                assertNull(firstInput.readLine());
                assertNull(secondInput.readLine());
            } finally {
                server.close();
            }
            running.get(2, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }
}
