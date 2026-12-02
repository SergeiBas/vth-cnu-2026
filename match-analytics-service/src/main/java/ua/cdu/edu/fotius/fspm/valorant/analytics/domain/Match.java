package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import java.util.Objects;

/** Domain representation of one player's recorded match result. */
public record Match(String id, String rosterId, String playerId, String mapName, boolean won,
                    int roundMargin, int kills, int deaths, int assists, int combatScore,
                    int deltaRR, String tierStatus) {
    public Match {
        requireText(id, "matchId");
        requireText(rosterId, "rosterId");
        requireText(playerId, "playerId");
        requireText(mapName, "mapName");
        requireText(tierStatus, "tierStatus");
        if (roundMargin < 0 || kills < 0 || deaths < 0 || assists < 0 || combatScore < 0) {
            throw new IllegalArgumentException("Match statistics cannot be negative");
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " must not be blank");
    }

    public String result() { return won ? "WIN" : "LOSS"; }
}
