package game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class BlackjackTable {
    private final Map<Integer, Hand> players = new LinkedHashMap<>();
    private final Map<Integer, GameState.Result> results = new LinkedHashMap<>();
    private final Supplier<Deck> decks;
    private List<Integer> turns = List.of();
    private Dealer dealer = new Dealer();
    private Deck deck;
    private int nextId = 1;
    private int turn;
    private boolean playing;

    public BlackjackTable() {
        this(() -> {
            Deck deck = new Deck();
            deck.shuffle();
            return deck;
        });
    }

    BlackjackTable(Supplier<Deck> decks) {
        this.decks = decks;
    }

    public int join() {
        if (playing || players.size() == 3) throw new IllegalStateException("Table unavailable");
        int id = nextId++;
        players.put(id, new Hand());
        return id;
    }

    public void leave(int id) {
        players.remove(id);
        results.remove(id);
        if (playing && getTurn() == id) advance();
    }

    public void startGame() {
        if (playing || players.isEmpty()) throw new IllegalStateException("Cannot start round");
        deck = decks.get();
        dealer = new Dealer();
        results.clear();
        players.replaceAll((id, hand) -> new Hand());
        turns = new ArrayList<>(players.keySet());
        turn = 0;
        for (int deal = 0; deal < 2; deal++) {
            for (Hand hand : players.values()) hand.addCard(deck.deal());
            dealer.getHand().addCard(deck.deal());
        }
        playing = true;
        if (dealer.getHand().isBlackjack()) finish();
        else advance();
    }

    public void hit(int id) {
        requireTurn(id);
        Hand hand = players.get(id);
        hand.addCard(deck.deal());
        if (hand.getScore() >= 21) {
            turn++;
            advance();
        }
    }

    public void stand(int id) {
        requireTurn(id);
        turn++;
        advance();
    }

    public boolean isPlaying() { return playing; }
    public int getTurn() { return playing && turn < turns.size() ? turns.get(turn) : -1; }
    public List<Integer> getPlayers() { return List.copyOf(players.keySet()); }
    public List<Card> getCards(int id) { return players.get(id).getCards(); }
    public int getScore(int id) { return players.get(id).getScore(); }
    public GameState.Result getResult(int id) { return results.get(id); }

    public List<Card> getDealerCards() {
        List<Card> cards = dealer.getHand().getCards();
        return playing ? cards.subList(0, 1) : cards;
    }

    private void requireTurn(int id) {
        if (!playing || getTurn() != id) throw new IllegalStateException("Not your turn");
    }

    private void advance() {
        while (turn < turns.size()) {
            Hand hand = players.get(turns.get(turn));
            if (hand != null && hand.getScore() < 21) return;
            turn++;
        }
        if (players.values().stream().anyMatch(hand -> !hand.isBust() && !hand.isBlackjack())) {
            dealer.play(deck);
        }
        finish();
    }

    private void finish() {
        Hand house = dealer.getHand();
        for (var entry : players.entrySet()) {
            Hand hand = entry.getValue();
            GameState.Result result;
            if (hand.isBust()) result = GameState.Result.DEALER_WIN;
            else if (hand.isBlackjack() != house.isBlackjack()) {
                result = hand.isBlackjack() ? GameState.Result.PLAYER_WIN : GameState.Result.DEALER_WIN;
            } else if (house.isBust() || hand.getScore() > house.getScore()) result = GameState.Result.PLAYER_WIN;
            else if (hand.getScore() < house.getScore()) result = GameState.Result.DEALER_WIN;
            else result = GameState.Result.PUSH;
            results.put(entry.getKey(), result);
        }
        playing = false;
    }
}
