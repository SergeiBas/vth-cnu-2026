package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import java.util.List;

/** Persistence boundary used by the application layer. */
public interface MatchRepository {
    void save(Match match);
    List<MatchHistory> findHistoryByPlayerId(String playerId);

    record MatchHistory(String matchId, String mapName, String result, int deltaRR, String tierStatus) {}
}
