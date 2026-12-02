package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import java.util.List;
import java.util.UUID;

import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.http.exceptions.HttpStatusException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

@Singleton
public class MatchApplicationService {
    private final MatchRepository matchRepository;
    private final RankCalculatorClient rankClient;
    private final RosterServiceClient rosterClient;

    @Inject
    public MatchApplicationService(MatchRepository matchRepository, RankCalculatorClient rankClient,
                                   RosterServiceClient rosterClient) {
        this.matchRepository = matchRepository;
        this.rankClient = rankClient;
        this.rosterClient = rosterClient;
    }

    public MatchSubmissionResult submit(MatchSubmission request, String token) {
        verifyRoster(request.rosterId(), token);
        var rating = rankClient.calculateRating(new RankCalculatorClient.RankCalculationRequest(
            request.isWin(), request.roundMargin(), request.kills(), request.deaths(), request.assists(),
            request.combatScore(), request.isAfk()));
        String matchId = UUID.randomUUID().toString();
        Match match = new Match(matchId, request.rosterId(), request.playerId(), request.mapName(), request.isWin(),
            request.roundMargin(), request.kills(), request.deaths(), request.assists(), request.combatScore(),
            rating.deltaRR(), rating.tierStatus());

        archiveRoster(request.rosterId(), token);
        try {
            matchRepository.save(match);
        } catch (Exception e) {
            try { rosterClient.unarchiveRoster(request.rosterId(), token); }
            catch (Exception ignored) { /* best-effort compensation, matching the original workflow */ }
            throw new HttpStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to persist match: " + e.getMessage());
        }
        return new MatchSubmissionResult(matchId, rating.deltaRR(), rating.tierStatus());
    }

    public List<MatchHistoryItem> getMatchHistory(String playerId) {
        return matchRepository.findHistoryByPlayerId(playerId).stream()
            .map(row -> new MatchHistoryItem(row.matchId(), row.mapName(), row.result(), row.deltaRR(), row.tierStatus()))
            .toList();
    }

    private void verifyRoster(String rosterId, String token) {
        try {
            var roster = rosterClient.getRoster(rosterId, token);
            if ("ARCHIVED".equals(roster.status())) throw new HttpStatusException(HttpStatus.CONFLICT, "Match already submitted for roster " + rosterId);
            if (!"LOCKED".equals(roster.status())) throw new HttpStatusException(HttpStatus.BAD_REQUEST,
                "Roster must be LOCKED before match submission (current status: " + roster.status() + ")");
        } catch (HttpStatusException e) {
            throw e;
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 404) throw new HttpStatusException(HttpStatus.BAD_REQUEST, "Roster not found for roster " + rosterId);
            throw new HttpStatusException(HttpStatus.BAD_REQUEST, "Could not verify roster status for roster " + rosterId + ": " + e.getMessage());
        } catch (Exception e) {
            throw new HttpStatusException(HttpStatus.BAD_REQUEST, "Could not verify roster status for roster " + rosterId + ": " + e.getMessage());
        }
    }

    private void archiveRoster(String rosterId, String token) {
        try {
            rosterClient.archiveRoster(rosterId, token);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 409) throw new HttpStatusException(HttpStatus.CONFLICT, "Match already submitted for roster " + rosterId);
            throw new HttpStatusException(HttpStatus.BAD_REQUEST, "Failed to archive roster " + rosterId + ": " + e.getMessage());
        } catch (Exception e) {
            throw new HttpStatusException(HttpStatus.BAD_REQUEST, "Failed to archive roster " + rosterId + ": " + e.getMessage());
        }
    }

    public record MatchSubmission(String rosterId, String playerId, String mapName, boolean isWin, int roundMargin,
                                  int kills, int deaths, int assists, int combatScore, boolean isAfk) {}
    public record MatchSubmissionResult(String matchId, int deltaRR, String tierStatus) {}
    public record MatchHistoryItem(String matchId, String mapName, String result, int deltaRR, String tierStatus) {}
}
