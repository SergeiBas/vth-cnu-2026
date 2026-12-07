package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import io.micronaut.http.HttpStatus;
import io.micronaut.http.exceptions.HttpStatusException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Match application service")
class MatchApplicationServiceTest {

    private static final String ROSTER_ID = "r-101";
    private static final String TOKEN = "Bearer test-token";

    private MatchRepository matchRepository;
    private RankCalculatorClient rankClient;
    private RosterServiceClient rosterClient;
    private MatchApplicationService service;

    @BeforeEach
    void setUp() {
        matchRepository = mock(MatchRepository.class);
        rankClient = mock(RankCalculatorClient.class);
        rosterClient = mock(RosterServiceClient.class);
        service = new MatchApplicationService(matchRepository, rankClient, rosterClient);
    }

    @Test
    @DisplayName("submits a locked roster, records the calculated rating, and archives it")
    void submitsLockedRoster() {
        when(rosterClient.getRoster(ROSTER_ID, TOKEN)).thenReturn(roster("LOCKED"));
        when(rankClient.calculateRating(any())).thenReturn(
            new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));

        var result = service.submit(submission(), TOKEN);

        assertFalse(result.matchId().isBlank());
        assertEquals(20, result.deltaRR());
        assertEquals("MAINTAINED", result.tierStatus());
        verify(rosterClient).archiveRoster(ROSTER_ID, TOKEN);
        var savedMatch = org.mockito.ArgumentCaptor.forClass(Match.class);
        verify(matchRepository).save(savedMatch.capture());
        assertEquals(result.matchId(), savedMatch.getValue().id());
        assertEquals("WIN", savedMatch.getValue().result());
        assertEquals(20, savedMatch.getValue().deltaRR());
    }

    @Test
    @DisplayName("rejects a draft roster before rating, archiving, or persistence")
    void rejectsDraftRoster() {
        when(rosterClient.getRoster(ROSTER_ID, TOKEN)).thenReturn(roster("DRAFT"));

        HttpStatusException error = assertThrows(HttpStatusException.class,
            () -> service.submit(submission(), TOKEN));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verifyNoInteractions(rankClient, matchRepository);
        verify(rosterClient, never()).archiveRoster(ROSTER_ID, TOKEN);
    }

    @Test
    @DisplayName("returns conflict when the roster has already been archived")
    void rejectsAlreadyArchivedRoster() {
        when(rosterClient.getRoster(ROSTER_ID, TOKEN)).thenReturn(roster("ARCHIVED"));

        HttpStatusException error = assertThrows(HttpStatusException.class,
            () -> service.submit(submission(), TOKEN));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verifyNoInteractions(rankClient, matchRepository);
        verify(rosterClient, never()).archiveRoster(ROSTER_ID, TOKEN);
    }

    @Test
    @DisplayName("unarchives the roster and reports server error when match persistence fails")
    void compensatesWhenPersistenceFails() {
        when(rosterClient.getRoster(ROSTER_ID, TOKEN)).thenReturn(roster("LOCKED"));
        when(rankClient.calculateRating(any())).thenReturn(
            new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));
        org.mockito.Mockito.doThrow(new IllegalStateException("database unavailable"))
            .when(matchRepository).save(any(Match.class));

        HttpStatusException error = assertThrows(HttpStatusException.class,
            () -> service.submit(submission(), TOKEN));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, error.getStatus());
        verify(rosterClient).archiveRoster(ROSTER_ID, TOKEN);
        verify(rosterClient).unarchiveRoster(ROSTER_ID, TOKEN);
    }

    @Test
    @DisplayName("maps repository match history to application history items")
    void returnsMatchHistory() {
        var row = new MatchRepository.MatchHistory("m-001", "Ascent", "WIN", 20, "MAINTAINED");
        when(matchRepository.findHistoryByPlayerId("p-001")).thenReturn(List.of(row));

        var history = service.getMatchHistory("p-001");

        assertEquals(1, history.size());
        assertEquals(new MatchApplicationService.MatchHistoryItem(
            "m-001", "Ascent", "WIN", 20, "MAINTAINED"), history.getFirst());
        verify(matchRepository).findHistoryByPlayerId("p-001");
    }

    private MatchApplicationService.MatchSubmission submission() {
        return new MatchApplicationService.MatchSubmission(
            ROSTER_ID, "p-001", "Ascent", true, 5, 22, 12, 5, 310, false);
    }

    private RosterServiceClient.RosterResponse roster(String status) {
        return new RosterServiceClient.RosterResponse(ROSTER_ID, "p-001", "Ascent", status, null, null);
    }
}
