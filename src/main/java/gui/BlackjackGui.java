package gui;

import client.BlackjackConnection;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

public class BlackjackGui extends JFrame {
    private static final Color FELT = new Color(15, 92, 63);
    private final JLabel dealerLabel = new JLabel("dealer", SwingConstants.CENTER);
    private final JLabel playerLabel = new JLabel("player", SwingConstants.CENTER);
    private final JLabel status = new JLabel("connecting…", SwingConstants.CENTER);
    private final JPanel dealerCards = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 4));
    private final JPanel playerCards = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 4));
    private final JButton newGame = new JButton("new game");
    private final JButton hit = new JButton("hit");
    private final JButton stand = new JButton("stand");
    private final JButton stats = new JButton("stats");
    private final JButton exit = new JButton("exit");
    private BlackjackConnection connection;
    private boolean playing;
    private final boolean multiplayer;
    private final JPanel seats = new JPanel(new GridLayout(1, 3, 10, 0));
    private boolean statsFailed;

    private BlackjackGui(String host, int port, boolean multiplayer) {
        super("Blackjack");
        this.multiplayer = multiplayer;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(760, 560);
        setLocationRelativeTo(null);
        buildTable();
        for (JButton button : List.of(newGame, hit, stand, stats, exit)) {
            button.addActionListener(e -> {
                if (button == newGame) send(multiplayer ? "TABLE" : "START");
                else if (button == hit) send("HIT");
                else if (button == stand) send("STAND");
                else if (button == stats) showStats();
                else closeConnection();
            });
        }
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { closeConnection(); }
        });
        updateButtons(false);
        connect(host, port);
    }

    private void buildTable() {
        JPanel table = new JPanel(new GridLayout(3, 1, 0, 10));
        table.setBackground(FELT);
        table.setBorder(new EmptyBorder(24, 24, 18, 24));
        setContentPane(table);
        table.add(hand("dealer", dealerLabel, dealerCards));
        seats.setOpaque(false);
        table.add(multiplayer ? seats : hand("player", playerLabel, playerCards));
        if (multiplayer) newGame.setText("refresh");

        JPanel controls = new JPanel(new BorderLayout(8, 8));
        controls.setOpaque(false);
        status.setForeground(Color.WHITE);
        status.setFont(new Font("SansSerif", Font.BOLD, 16));
        controls.add(status, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        buttons.setOpaque(false);
        for (JButton button : List.of(newGame, hit, stand, stats, exit)) {
            button.setPreferredSize(new Dimension(108, 40));
            buttons.add(button);
        }
        controls.add(buttons, BorderLayout.SOUTH);
        table.add(controls);
    }

    private JPanel hand(String name, JLabel score, JPanel cards) {
        JPanel hand = new JPanel(new BorderLayout(4, 8));
        hand.setOpaque(false);
        score.setText(name);
        score.setForeground(Color.WHITE);
        score.setFont(new Font("SansSerif", Font.BOLD, 17));
        hand.add(score, BorderLayout.NORTH);
        cards.setOpaque(false);
        JScrollPane scroll = new JScrollPane(cards);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        hand.add(scroll, BorderLayout.CENTER);
        return hand;
    }

    private void connect(String host, int port) {
        work(() -> {
            connection = new BlackjackConnection(host, port);
            return multiplayer ? connection.send("JOIN") : "connected";
        }, response -> {
            if (multiplayer) showState(response);
            else status.setText("ready");
            updateButtons(true);
        });
    }

    private void send(String command) {
        work(() -> connection.send(command), this::showState);
    }

    private void showStats() {
        work(() -> connection.send("STATS"), response -> JOptionPane.showMessageDialog(
                this, response, "stats", JOptionPane.INFORMATION_MESSAGE));
    }

    private void work(Task task, java.util.function.Consumer<String> result) {
        updateButtons(false);
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception { return task.run(); }
            @Override protected void done() {
                try {
                    result.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    disconnect("request interrupted");
                } catch (ExecutionException e) {
                    disconnect("server disconnected");
                }
                updateButtons(connection != null);
            }
        }.execute();
    }

    private void showState(String response) {
        if (response.startsWith("Statistics could not be saved")) {
            statsFailed = true;
            playing = false;
            status.setText("statistics could not be saved");
            return;
        }
        if (response.startsWith("Invalid action:") || response.startsWith("Unknown command")) {
            status.setText(response);
            return;
        }
        if (multiplayer) {
            showTable(response);
            return;
        }
        List<String> player = cards(response, "Player: ");
        List<String> dealer = cards(response, "; Dealer: ");
        showCards(playerCards, player);
        showCards(dealerCards, dealer);

        int scoreStart = response.indexOf("(score: ");
        int scoreEnd = response.indexOf(')', scoreStart);
        playerLabel.setText(scoreStart < 0 ? "player" : "player - "
                + response.substring(scoreStart + 8, scoreEnd));
        int resultStart = response.indexOf("; Result: ");
        if (resultStart >= 0) {
            String result = response.substring(resultStart + 10, response.indexOf('.', resultStart))
                    .replace('_', ' ').toLowerCase();
            statsFailed = response.contains("Statistics could not be saved");
            status.setText(statsFailed ? result + " - statistics could not be saved" : result);
            playing = false;
        } else {
            status.setText(response.contains("Enter HIT or STAND") ? "your turn" : response);
            playing = response.contains("Enter HIT or STAND");
        }
        dealerLabel.setText("dealer - " + (playing ? "up card score: " : "score: ") + score(dealer));
    }

    private void showTable(String response) {
        List<String> dealer = cards(response, "; Dealer: ");
        showCards(dealerCards, dealer);
        dealerLabel.setText("dealer - score: " + score(dealer));
        String seat = response.substring(6, response.indexOf(';'));
        int turnStart = response.indexOf("; Turn: ") + 8;
        String turn = response.substring(turnStart, response.indexOf(';', turnStart));
        seats.removeAll();
        for (String id : cards(response, "; Players: ")) {
            List<String> cards = cards(response, "; Player " + id + ": ");
            JPanel panel = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 4));
            String title = "player " + id + (id.equals(seat) ? " (you)" : "")
                    + " - " + score(cards) + (id.equals(turn) ? " - turn" : "");
            seats.add(hand(title, new JLabel(title, SwingConstants.CENTER), panel));
            showCards(panel, cards);
        }
        seats.revalidate();
        seats.repaint();
        status.setText(turn.equals("-1") ? "table ready - refresh to view changes" : "player " + turn + "'s turn");
    }

    private int score(List<String> cards) {
        int total = 0;
        boolean ace = false;
        for (String card : cards) {
            String rank = card.split(" of ")[0];
            switch (rank) {
                case "ACE" -> { total++; ace = true; }
                case "TWO" -> total += 2;
                case "THREE" -> total += 3;
                case "FOUR" -> total += 4;
                case "FIVE" -> total += 5;
                case "SIX" -> total += 6;
                case "SEVEN" -> total += 7;
                case "EIGHT" -> total += 8;
                case "NINE" -> total += 9;
                case "TEN", "JACK", "QUEEN", "KING" -> total += 10;
                default -> { }
            }
        }
        return ace && total + 10 <= 21 ? total + 10 : total;
    }

    private List<String> cards(String response, String marker) {
        int start = response.indexOf(marker);
        if (start < 0) return List.of();
        start = response.indexOf('[', start + marker.length()) + 1;
        int end = response.indexOf(']', start);
        if (start == 0 || end < 0 || start == end) return List.of();
        List<String> cards = new ArrayList<>();
        for (String card : response.substring(start, end).split(", ")) cards.add(card);
        return cards;
    }

    private void showCards(JPanel panel, List<String> cards) {
        panel.removeAll();
        for (String card : cards) panel.add(new CardView(card));
        panel.revalidate();
        panel.repaint();
    }

    private void updateButtons(boolean enabled) {
        newGame.setEnabled(enabled && !playing && !statsFailed);
        hit.setEnabled(enabled && playing && !multiplayer);
        stand.setEnabled(enabled && playing && !multiplayer);
        exit.setEnabled(true);
    }

    private void disconnect(String message) {
        playing = false;
        status.setText(message);
        try {
            if (connection != null) connection.close();
        } catch (IOException ignored) { }
        connection = null;
    }

    private void closeConnection() {
        try {
            if (connection != null) connection.close();
        } catch (IOException ignored) { }
        connection = null;
        dispose();
    }

    @FunctionalInterface private interface Task { String run() throws Exception; }

    private static class CardView extends JPanel {
        private final String rank;
        private final String suit;
        private final Color ink;

        CardView(String card) {
            String[] parts = card.split(" of ");
            rank = shortRank(parts[0]);
            suit = parts.length > 1 ? shortSuit(parts[1]) : "?";
            ink = suit.equals("H") || suit.equals("D") ? new Color(180, 35, 44) : Color.BLACK;
            setPreferredSize(new Dimension(76, 108));
            setOpaque(false);
        }

        private static String shortRank(String rank) {
            return switch (rank) {
                case "ACE" -> "A"; case "JACK" -> "J"; case "QUEEN" -> "Q"; case "KING" -> "K";
                case "TWO" -> "2"; case "THREE" -> "3"; case "FOUR" -> "4"; case "FIVE" -> "5";
                case "SIX" -> "6"; case "SEVEN" -> "7"; case "EIGHT" -> "8"; case "NINE" -> "9";
                case "TEN" -> "10"; default -> "?";
            };
        }

        private static String shortSuit(String suit) {
            return switch (suit) {
                case "HEARTS" -> "H"; case "DIAMONDS" -> "D"; case "CLUBS" -> "C";
                case "SPADES" -> "S"; default -> "?";
            };
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.BLACK);
            g.fillRoundRect(3, 4, 70, 100, 10, 10);
            g.setColor(Color.WHITE);
            g.fillRoundRect(1, 1, 70, 100, 10, 10);
            g.setColor(ink);
            g.setFont(new Font("SansSerif", Font.BOLD, 19));
            g.drawString(rank, 10, 27);
            g.setFont(new Font("SansSerif", Font.BOLD, 23));
            g.drawString(suit, 29, 66);
            g.dispose();
        }
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5055;
        boolean multiplayer = args.length > 2 && args[2].equalsIgnoreCase("table");
        SwingUtilities.invokeLater(() -> new BlackjackGui(host, port, multiplayer).setVisible(true));
    }
}
