package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import java.util.List;
import java.util.UUID;

import io.micronaut.http.client.exceptions.HttpClientException;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

@Singleton
public class MatchApplicationService {
    private static final Logger LOG = LoggerFactory.getLogger(MatchApplicationService.class);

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
        RankCalculatorClient.RankCalculationResponse rating;
        try {
            rating = rankClient.calculateRating(new RankCalculatorClient.RankCalculationRequest(
                request.isWin(), request.roundMargin(), request.kills(), request.deaths(), request.assists(),
                request.combatScore(), request.isAfk()));
        } catch (HttpClientException e) {
            throw new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_UNAVAILABLE,
                "Rating service is temporarily unavailable");
        } catch (Exception e) {
            throw new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_FAILURE,
                "Rating service could not calculate the result");
        }
        String matchId = UUID.randomUUID().toString();
        Match match = new Match(matchId, request.rosterId(), request.playerId(), request.mapName(), request.isWin(),
            request.roundMargin(), request.kills(), request.deaths(), request.assists(), request.combatScore(),
            rating.deltaRR(), rating.tierStatus());

        archiveRoster(request.rosterId(), token);
        try {
            matchRepository.save(match);
        } catch (Exception e) {
            LOG.error("Could not persist match {}; attempting roster compensation", matchId, e);
            try { rosterClient.unarchiveRoster(request.rosterId(), token); }
            catch (Exception compensationError) {
                LOG.error("Could not compensate roster {} after failed match persistence", request.rosterId(), compensationError);
            }
            throw new MatchSubmissionException(MatchSubmissionException.Code.PERSISTENCE_FAILURE,
                "Failed to persist match " + matchId);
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
            if ("ARCHIVED".equals(roster.status())) throw new MatchSubmissionException(
                MatchSubmissionException.Code.MATCH_ALREADY_SUBMITTED, "Match already submitted for roster " + rosterId);
            if (!"LOCKED".equals(roster.status())) throw new MatchSubmissionException(
                MatchSubmissionException.Code.ROSTER_NOT_LOCKED, "Roster must be LOCKED before match submission");
        } catch (MatchSubmissionException e) {
            throw e;
        } catch (HttpClientResponseException e) {
            throw mapRosterResponseError(e, rosterId);
        } catch (HttpClientException e) {
            throw new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_UNAVAILABLE,
                "Roster service is temporarily unavailable");
        } catch (Exception e) {
            throw new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_FAILURE,
                "Could not verify roster status for roster " + rosterId);
        }
    }

    private void archiveRoster(String rosterId, String token) {
        try {
            rosterClient.archiveRoster(rosterId, token);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 409) throw new MatchSubmissionException(
                MatchSubmissionException.Code.MATCH_ALREADY_SUBMITTED, "Match already submitted for roster " + rosterId);
            if (e.getStatus().getCode() == 401) throw new MatchSubmissionException(
                MatchSubmissionException.Code.UNAUTHORIZED, "The provided token is invalid or expired");
            if (e.getStatus().getCode() == 403) throw new MatchSubmissionException(
                MatchSubmissionException.Code.FORBIDDEN, "Only the roster captain can submit a match");
            if (e.getStatus().getCode() == 404) throw new MatchSubmissionException(
                MatchSubmissionException.Code.ROSTER_NOT_FOUND, "Roster not found: " + rosterId);
            throw new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_FAILURE,
                "Could not archive roster " + rosterId);
        } catch (HttpClientException e) {
            throw new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_UNAVAILABLE,
                "Roster service is temporarily unavailable");
        } catch (Exception e) {
            throw new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_FAILURE,
                "Could not archive roster " + rosterId);
        }
    }

    private MatchSubmissionException mapRosterResponseError(HttpClientResponseException error, String rosterId) {
        return switch (error.getStatus().getCode()) {
            case 404 -> new MatchSubmissionException(MatchSubmissionException.Code.ROSTER_NOT_FOUND,
                "Roster not found: " + rosterId);
            case 401 -> new MatchSubmissionException(MatchSubmissionException.Code.UNAUTHORIZED,
                "The provided token is invalid or expired");
            case 403 -> new MatchSubmissionException(MatchSubmissionException.Code.FORBIDDEN,
                "You are not allowed to access this roster");
            default -> new MatchSubmissionException(MatchSubmissionException.Code.UPSTREAM_FAILURE,
                "Could not verify roster status for roster " + rosterId);
        };
    }

    public record MatchSubmission(String rosterId, String playerId, String mapName, boolean isWin, int roundMargin,
                                  int kills, int deaths, int assists, int combatScore, boolean isAfk) {}
    public record MatchSubmissionResult(String matchId, int deltaRR, String tierStatus) {}
    public record MatchHistoryItem(String matchId, String mapName, String result, int deltaRR, String tierStatus) {}
}
