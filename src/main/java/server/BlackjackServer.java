package server;

import game.BlackjackGame;
import game.BlackjackTable;
import game.GameState;
import storage.GameStats;
import storage.StatsStorage;

import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public class BlackjackServer implements AutoCloseable {
    private final ServerSocket serverSocket;
    private final BlackjackTable table = new BlackjackTable();
    private final Set<Integer> ready = new HashSet<>();
    private final Set<Socket> clients = new HashSet<>();
    private final ExecutorService workers = Executors.newCachedThreadPool();
    private final StatsStorage storage;
    private GameStats stats;
    private volatile boolean statsFailed;

    public BlackjackServer(int port) throws IOException {
        this(port, Path.of(System.getProperty("user.home"), ".blackjack-stats.properties"));
    }

    public BlackjackServer(int port, Path statsPath) throws IOException {
        storage = new StatsStorage(statsPath);
        stats = storage.loadStats();
        serverSocket = new ServerSocket(port);
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    public void startServer() throws IOException {
        while (!serverSocket.isClosed()) {
            Socket client;
            try {
                client = serverSocket.accept();
            } catch (IOException e) {
                if (serverSocket.isClosed()) {
                    return;
                }
                throw e;
            }
            synchronized (this) {
                if (serverSocket.isClosed()) {
                    client.close();
                    return;
                }
                clients.add(client);
                workers.submit(() -> {
                    try (client) {
                        handleClient(client);
                    } catch (IOException e) {
                        if (!serverSocket.isClosed()) {
                            System.err.println("Connection error: " + e.getMessage());
                        }
                    } finally {
                        synchronized (this) {
                            clients.remove(client);
                        }
                    }
                });
            }
        }
    }

    private void handleClient(Socket client) throws IOException {
        int seat = -1;
        try (BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter output = new PrintWriter(client.getOutputStream(), true, StandardCharsets.UTF_8)) {
            BlackjackGame game = new BlackjackGame();
            String command;
            while ((command = input.readLine()) != null) {
                String action = command.trim().toUpperCase(Locale.ROOT);
                if (action.equals("QUIT")) {
                    output.println("Goodbye.");
                    return;
                }
                if (action.equals("JOIN") || action.equals("TABLE")) {
                    synchronized (table) {
                        try {
                            if (action.equals("JOIN") && seat == -1) seat = table.join();
                            if (seat == -1) throw new IllegalStateException("Join the table first");
                            output.println(formatTable(seat));
                        } catch (IllegalStateException e) {
                            output.println("Invalid action: " + e.getMessage());
                        }
                    }
                    continue;
                }
                if (seat != -1 && !action.equals("STATS")) {
                    synchronized (table) {
                        try {
                            if (statsFailed) throw new IllegalStateException("Statistics storage is unavailable");
                            switch (action) {
                                case "READY" -> {
                                    if (table.isPlaying()) throw new IllegalStateException("Round in progress");
                                    ready.add(seat);
                                    if (ready.containsAll(table.getPlayers())) {
                                        ready.clear();
                                        table.startGame();
                                        saveTableResults();
                                    }
                                }
                                case "HIT", "STAND" -> {
                                    if (action.equals("HIT")) table.hit(seat);
                                    else table.stand(seat);
                                    saveTableResults();
                                }
                                default -> throw new IllegalStateException("Use READY, HIT, STAND or TABLE");
                            }
                            output.println(formatTable(seat));
                        } catch (IllegalStateException | IOException | IllegalArgumentException | ArithmeticException e) {
                            output.println("Invalid action: " + e.getMessage());
                        }
                    }
                    continue;
                }
                if (action.equals("STATS")) {
                    output.println(formatStats());
                    continue;
                }
                if (statsFailed) {
                    output.println("Statistics could not be saved. Restart the server after checking storage.");
                    continue;
                }
                try {
                    switch (action) {
                        case "START" -> game.startGame();
                        case "HIT" -> game.hit();
                        case "STAND" -> game.stand();
                        default -> {
                            output.println("Unknown command. Use START, HIT, STAND, STATS, or QUIT.");
                            continue;
                        }
                    }
                    GameState state = game.getGameState();
                    String response = formatState(state);
                    if (state.getStatus() == GameState.Status.FINISHED) {
                        try {
                            saveResult(state.getResult());
                        } catch (IOException | IllegalArgumentException | ArithmeticException e) {
                            statsFailed = true;
                            System.err.println("Could not save statistics: " + e.getMessage());
                            response = response.replace(" Enter START for another round.", "")
                                    + " Statistics could not be saved; ask the server operator to check storage.";
                        }
                    }
                    output.println(response);
                } catch (IllegalStateException e) {
                    output.println("Invalid action: " + e.getMessage());
                }
            }
        } finally {
            synchronized (table) {
                if (seat != -1) {
                    boolean playing = table.isPlaying();
                    ready.remove(seat);
                    table.leave(seat);
                    if (playing && !table.isPlaying()) {
                        try { saveTableResults(); }
                        catch (IOException | IllegalArgumentException | ArithmeticException e) { statsFailed = true; }
                    }
                }
            }
        }
    }

    private String formatTable(int seat) {
        String message = "Seat: " + seat + "; Players: " + table.getPlayers()
                + "; Ready: " + table.getPlayers().stream().filter(ready::contains).toList()
                + "; Turn: " + table.getTurn() + "; Dealer: " + table.getDealerCards();
        for (int id : table.getPlayers()) {
            message += "; Player " + id + ": " + table.getCards(id)
                    + " (score: " + table.getScore(id) + "); Result " + id + ": " + table.getResult(id);
        }
        return message;
    }

    private void saveTableResults() throws IOException {
        if (table.isPlaying()) return;
        try {
            for (int id : table.getPlayers()) saveResult(table.getResult(id));
        } catch (IOException | IllegalArgumentException | ArithmeticException e) {
            statsFailed = true;
            throw e;
        }
    }

    private synchronized String formatStats() {
        return "Games: " + stats.gamesPlayed() + "; Wins: " + stats.wins()
                + "; Losses: " + stats.losses() + "; Pushes: " + stats.pushes();
    }

    private synchronized void saveResult(GameState.Result result) throws IOException {
        if (statsFailed) {
            throw new IOException("Statistics storage is unavailable");
        }
        GameStats updated = new GameStats(
                Math.addExact(stats.wins(), result == GameState.Result.PLAYER_WIN ? 1 : 0),
                Math.addExact(stats.losses(), result == GameState.Result.DEALER_WIN ? 1 : 0),
                Math.addExact(stats.pushes(), result == GameState.Result.PUSH ? 1 : 0));
        try {
            storage.saveStats(updated);
        } catch (IOException e) {
            statsFailed = true;
            throw e;
        }
        stats = updated;
    }

    private String formatState(GameState state) {
        String message = "Player: " + state.getPlayerCards() + " (score: " + state.getPlayerScore()
                + "); Dealer: " + state.getDealerCards();
        if (state.getStatus() == GameState.Status.FINISHED) {
            return message + "; Result: " + state.getResult() + ". Enter START for another round.";
        }
        return message + "; Enter HIT or STAND.";
    }

    @Override
    public synchronized void close() throws IOException {
        IOException failure = null;
        try {
            serverSocket.close();
        } catch (IOException e) {
            failure = e;
        }
        for (Socket client : clients) {
            try {
                client.close();
            } catch (IOException e) {
                failure = e;
            }
        }
        workers.shutdownNow();
        if (failure != null) {
            throw failure;
        }
    }

    public static void main(String[] args) {
        try {
            int port = args.length == 0 ? 5055 : Integer.parseInt(args[0]);
            try (BlackjackServer server = new BlackjackServer(port)) {
                System.out.println("Server listening on port " + server.getPort());
                server.startServer();
            }
        } catch (IllegalArgumentException | IOException e) {
            System.err.println("Server error: " + e.getMessage());
        }
    }
}
