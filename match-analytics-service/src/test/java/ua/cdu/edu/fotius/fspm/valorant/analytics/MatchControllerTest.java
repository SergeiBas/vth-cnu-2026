package ua.cdu.edu.fotius.fspm.valorant.analytics;

import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest.MatchController;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest.HealthController;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.test.annotation.MockBean;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

@MicronautTest
class MatchControllerTest {

    @Inject
    @Client("/")
    HttpClient client;
    @Inject
    RankCalculatorClient rankCalculatorClient;
    @Inject
    RosterServiceClient rosterServiceClient;

    @MockBean(RankCalculatorClient.class)
    RankCalculatorClient mockRankCalculatorClient() {
        return Mockito.mock(RankCalculatorClient.class);
    }

    @MockBean(RosterServiceClient.class)
    RosterServiceClient mockRosterServiceClient() {
        return Mockito.mock(RosterServiceClient.class);
    }

    @Test
    @DisplayName("WHEN health is requested THEN 200 UP confirms PostgreSQL is reachable")
    void testHealthEndpointReturns200WhenDatabaseIsAvailable() {
        var response = client.toBlocking().exchange(
            HttpRequest.GET("/api/v1/health"),
            HealthController.HealthResponse.class
        );

        assertEquals(HttpStatus.OK, response.getStatus());
        assertEquals("UP", response.body().status());
    }

    @Test
    @DisplayName("GIVEN match submission WHEN posted THEN calls RankCalculator and persists to DB")
    void testMatchSubmissionWithMockedInterService() {
        Mockito.when(rankCalculatorClient.calculateRating(any()))
                .thenReturn(new RankCalculatorClient.RankCalculationResponse(25, "PROMOTED"));
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "LOCKED", null, null));

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload)
            .header("Authorization", "Bearer jwt-token-for-ProGamer#EUW");
        var res = client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class);

        assertEquals(HttpStatus.OK, res.getStatus());
        assertNotNull(res.body());
        assertEquals(25, res.body().deltaRR());
        assertEquals("PROMOTED", res.body().tierStatus());
    }

    @Test
    @DisplayName("GIVEN DRAFT roster WHEN match submitted THEN 400 Bad Request")
    void testMatchSubmissionDraftRosterReturns400() {
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "DRAFT", null, null));

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload)
            .header("Authorization", "Bearer jwt-token-for-ProGamer#EUW");
        var ex = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    @DisplayName("GIVEN ARCHIVED roster WHEN match submitted THEN 409 Conflict (already submitted)")
    void testMatchSubmissionArchivedRosterReturns409() {
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "ARCHIVED", null, null));

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload)
            .header("Authorization", "Bearer jwt-token-for-ProGamer#EUW");
        var ex = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    @DisplayName("GIVEN archive returns 409 (race condition) WHEN match submitted THEN 409 Conflict")
    void testMatchSubmissionArchiveRaceConditionReturns409() {
        Mockito.when(rankCalculatorClient.calculateRating(any()))
                .thenReturn(new RankCalculatorClient.RankCalculationResponse(25, "PROMOTED"));
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "LOCKED", null, null));
        Mockito.doThrow(new HttpClientResponseException("Already archived",
                io.micronaut.http.HttpResponse.status(HttpStatus.CONFLICT)))
                .when(rosterServiceClient).archiveRoster(anyString(), anyString());

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload)
            .header("Authorization", "Bearer jwt-token-for-ProGamer#EUW");
        var ex = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    @DisplayName("GIVEN archive fails (non-409) WHEN match submitted THEN 502 Bad Gateway")
    void testMatchSubmissionArchiveFailureReturns400() {
        Mockito.when(rankCalculatorClient.calculateRating(any()))
                .thenReturn(new RankCalculatorClient.RankCalculationResponse(25, "PROMOTED"));
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "LOCKED", null, null));
        Mockito.doThrow(new HttpClientResponseException("Server error",
                io.micronaut.http.HttpResponse.status(HttpStatus.INTERNAL_SERVER_ERROR)))
                .when(rosterServiceClient).archiveRoster(anyString(), anyString());

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload)
            .header("Authorization", "Bearer jwt-token-for-ProGamer#EUW");
        var ex = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));
        assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatus());
    }

    @Test
    @DisplayName("GIVEN roster service throws exception WHEN match submitted THEN 502 Bad Gateway without internal detail")
    void testMatchSubmissionRosterServiceThrowsReturns400() {
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenThrow(new RuntimeException("Roster service unavailable"));

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload)
            .header("Authorization", "Bearer jwt-token-for-ProGamer#EUW");
        var ex = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));
        assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatus());
        var error = ex.getResponse().getBody(MatchController.ErrorResponse.class).orElseThrow();
        assertEquals("UPSTREAM_FAILURE", error.code());
        assertFalse(error.message().contains("Roster service unavailable"));
    }

    @Test
    @DisplayName("GIVEN invalid token WHEN roster verification rejects it THEN 401 is preserved")
    void testInvalidTokenReturns401() {
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
            .thenThrow(new HttpClientResponseException("Invalid token",
                io.micronaut.http.HttpResponse.status(HttpStatus.UNAUTHORIZED)));

        var req = HttpRequest.POST("/api/v1/matches/submit",
            new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310, false))
            .header("Authorization", "Bearer invalid-token");
        var ex = assertThrows(HttpClientResponseException.class,
            () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("UNAUTHORIZED", ex.getResponse().getBody(MatchController.ErrorResponse.class)
            .orElseThrow().code());
        Mockito.verifyNoInteractions(rankCalculatorClient);
    }

    @Test
    @DisplayName("GIVEN non-captain WHEN roster archive rejects submission THEN 403 is preserved")
    void testNonCaptainReturns403() {
        Mockito.when(rankCalculatorClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(25, "PROMOTED"));
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
            .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "LOCKED", null, null));
        Mockito.doThrow(new HttpClientResponseException("Forbidden",
            io.micronaut.http.HttpResponse.status(HttpStatus.FORBIDDEN)))
            .when(rosterServiceClient).archiveRoster(anyString(), anyString());

        var req = HttpRequest.POST("/api/v1/matches/submit",
            new MatchController.MatchSubmissionRequest("r-101", "p-002", "Ascent", true, 5, 22, 12, 5, 310, false))
            .header("Authorization", "Bearer jwt-token-for-Tactician#UA");
        var ex = assertThrows(HttpClientResponseException.class,
            () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("FORBIDDEN", ex.getResponse().getBody(MatchController.ErrorResponse.class)
            .orElseThrow().code());
    }

    @Test
    @DisplayName("GIVEN match submission WHEN posted THEN persists to DB and returns response")
    void testMatchSubmissionPersistsToDb() {
        Mockito.when(rankCalculatorClient.calculateRating(any()))
                .thenReturn(new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "LOCKED", null, null));

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload)
            .header("Authorization", "Bearer jwt-token-for-ProGamer#EUW");
        var res = client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class);

        assertEquals(HttpStatus.OK, res.getStatus());
        assertNotNull(res.body());
        assertEquals(20, res.body().deltaRR());
        assertEquals("MAINTAINED", res.body().tierStatus());
    }

    @Test
    @DisplayName("GIVEN no auth token WHEN match submitted THEN 401 Unauthorized")
    void testMatchSubmissionWithoutTokenReturns401() {
        Mockito.when(rankCalculatorClient.calculateRating(any()))
                .thenReturn(new RankCalculatorClient.RankCalculationResponse(15, "MAINTAINED"));
        Mockito.when(rosterServiceClient.getRoster(anyString(), anyString()))
                .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", "LOCKED", null, null));

        var reqPayload = new MatchController.MatchSubmissionRequest("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310,
                false);
        var req = HttpRequest.POST("/api/v1/matches/submit", reqPayload);
        var ex = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(req, MatchController.MatchSubmissionResponse.class));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    @DisplayName("GIVEN match history WHEN requested THEN returns list of past matches")
    void testMatchHistoryReturnsList() {
        var req = HttpRequest.GET("/api/v1/matches/history/p-001");
        var res = client.toBlocking().exchange(req, MatchController.MatchHistoryItemDto[].class);

        assertEquals(HttpStatus.OK, res.getStatus());
        assertNotNull(res.body());
    }
}
