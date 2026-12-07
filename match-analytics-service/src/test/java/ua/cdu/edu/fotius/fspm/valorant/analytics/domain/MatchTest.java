package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Match domain model")
class MatchTest {

    @Test
    @DisplayName("maps a winning match to WIN")
    void winningMatchHasWinResult() {
        Match match = match(true);

        assertEquals("WIN", match.result());
    }

    @Test
    @DisplayName("maps a losing match to LOSS")
    void losingMatchHasLossResult() {
        Match match = match(false);

        assertEquals("LOSS", match.result());
    }

    @Test
    @DisplayName("rejects a missing match identifier")
    void rejectsBlankId() {
        assertThrows(IllegalArgumentException.class, () -> new Match(
            " ", "r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310, 20, "MAINTAINED"));
    }

    @Test
    @DisplayName("rejects negative match statistics")
    void rejectsNegativeStatistics() {
        assertThrows(IllegalArgumentException.class, () -> new Match(
            "m-001", "r-101", "p-001", "Ascent", true, 5, -1, 12, 5, 310, 20, "MAINTAINED"));
    }

    private Match match(boolean won) {
        return new Match("m-001", "r-101", "p-001", "Ascent", won,
            5, 22, 12, 5, 310, 20, "MAINTAINED");
    }
}
