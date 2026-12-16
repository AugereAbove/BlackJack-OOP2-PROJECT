package game;

import org.junit.jupiter.api.Test;
import java.util.ArrayDeque;
import java.util.Arrays;
import static game.Card.Rank.*;
import static org.junit.jupiter.api.Assertions.*;

class BlackjackTableTest {
    private BlackjackTable table(Card.Rank... ranks) {
        return new BlackjackTable(() -> new Deck() {
            final ArrayDeque<Card.Rank> cards = new ArrayDeque<>(Arrays.asList(ranks));
            @Override public Card deal() { return new Card(cards.remove(), Card.Suit.CLUBS); }
        });
    }

    @Test void sharesDealerAndEnforcesTurnsAndCapacity() {
        BlackjackTable table = table(TEN, NINE, EIGHT, TEN, EIGHT, NINE, TEN, SEVEN);
        int first = table.join(), second = table.join(), third = table.join();
        assertThrows(IllegalStateException.class, table::join);
        table.startGame();
        assertEquals(1, table.getDealerCards().size());
        assertEquals(first, table.getTurn());
        assertThrows(IllegalStateException.class, () -> table.hit(second));
        table.stand(first);
        table.stand(second);
        table.stand(third);
        assertFalse(table.isPlaying());
        assertEquals(2, table.getDealerCards().size());
        assertEquals(GameState.Result.PLAYER_WIN, table.getResult(first));
        assertEquals(GameState.Result.PLAYER_WIN, table.getResult(second));
        assertEquals(GameState.Result.PLAYER_WIN, table.getResult(third));
        assertThrows(IllegalStateException.class, () -> table.hit(first));
    }

    @Test void leavingCurrentSeatAdvancesTurn() {
        BlackjackTable table = table(TEN, NINE, TEN, EIGHT, EIGHT, SEVEN);
        int first = table.join(), second = table.join();
        table.startGame();
        table.leave(first);
        assertEquals(second, table.getTurn());
        table.stand(second);
        assertFalse(table.isPlaying());
    }

    @Test void naturalsResetAndSnapshots() {
        BlackjackTable table = table(ACE, TEN, KING, SEVEN);
        int id = table.join();
        table.startGame();
        assertFalse(table.isPlaying());
        assertEquals(GameState.Result.PLAYER_WIN, table.getResult(id));
        assertThrows(UnsupportedOperationException.class, () -> table.getCards(id).clear());
        table.startGame();
        assertEquals(2, table.getCards(id).size());
    }
    @Test void bustMovesToNextPlayerAndDealerDrawsOnce() {
        BlackjackTable table = table(TEN, TEN, SIX, SIX, EIGHT, TEN, KING, EIGHT);
        int first = table.join(), second = table.join();
        table.startGame();
        table.hit(first);
        assertEquals(second, table.getTurn());
        table.stand(second);
        assertEquals(24, table.getDealerCards().stream().mapToInt(Card::getValue).sum());
        assertEquals(GameState.Result.DEALER_WIN, table.getResult(first));
        assertEquals(GameState.Result.PLAYER_WIN, table.getResult(second));
    }

    @Test void dealerNaturalBeatsOrdinaryHandAndPushesNatural() {
        BlackjackTable table = table(ACE, TEN, ACE, KING, NINE, KING);
        int first = table.join(), second = table.join();
        table.startGame();
        assertFalse(table.isPlaying());
        assertEquals(GameState.Result.PUSH, table.getResult(first));
        assertEquals(GameState.Result.DEALER_WIN, table.getResult(second));
    }

    @Test void rejectsJoiningAndStartingDuringRound() {
        BlackjackTable table = table(TEN, TEN, EIGHT, SEVEN);
        int id = table.join();
        table.startGame();
        assertThrows(IllegalStateException.class, table::join);
        assertThrows(IllegalStateException.class, table::startGame);
        table.leave(id);
        assertFalse(table.isPlaying());
        assertThrows(IllegalStateException.class, table::startGame);
        assertTrue(table.join() > id);
    }}

