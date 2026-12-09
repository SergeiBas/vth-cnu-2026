package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest;

import java.util.List;
import java.util.Optional;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.Post;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Inject;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchSubmissionException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService.MatchSubmission;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService.MatchSubmissionResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService.MatchHistoryItem;

@Controller("/api/v1/matches")
public class MatchController {

    private final MatchApplicationService matchApplicationService;

    @Inject
    public MatchController(MatchApplicationService matchApplicationService) {
        this.matchApplicationService = matchApplicationService;
    }

    @Serdeable public record MatchSubmissionRequest(String rosterId, String playerId, String mapName, boolean isWin, int roundMargin, int kills, int deaths, int assists, int combatScore, boolean isAfk) {}
    @Serdeable public record MatchSubmissionResponse(String matchId, int deltaRR, String tierStatus) {}
    @Serdeable public record MatchHistoryItemDto(String matchId, String mapName, String result, int deltaRR, String tierStatus) {}
    @Serdeable public record ErrorResponse(String code, String message) {}

    @ExecuteOn(TaskExecutors.BLOCKING)
    @Post("/submit")
    public HttpResponse<?> submitMatch(@Body MatchSubmissionRequest request,
                                       @Header("Authorization") Optional<String> authHeader) {
        String token = authHeader
            .filter(h -> !h.isBlank() && h.startsWith("Bearer "))
            .orElse(null);
        if (token == null) {
            return HttpResponse.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse("MISSING_TOKEN", "Authorization header with Bearer token is required"));
        }

        try {
            MatchSubmissionResult result = matchApplicationService.submit(new MatchSubmission(
                request.rosterId(), request.playerId(), request.mapName(), request.isWin(), request.roundMargin(),
                request.kills(), request.deaths(), request.assists(), request.combatScore(), request.isAfk()
            ), token);
            return HttpResponse.ok(new MatchSubmissionResponse(result.matchId(), result.deltaRR(), result.tierStatus()));
        } catch (MatchSubmissionException e) {
            return HttpResponse.status(statusFor(e.code())).body(new ErrorResponse(e.code().name(), e.getMessage()));
        }
    }

    private HttpStatus statusFor(MatchSubmissionException.Code code) {
        return switch (code) {
            case ROSTER_NOT_FOUND, ROSTER_NOT_LOCKED -> HttpStatus.BAD_REQUEST;
            case MATCH_ALREADY_SUBMITTED -> HttpStatus.CONFLICT;
            case UNAUTHORIZED -> HttpStatus.UNAUTHORIZED;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case UPSTREAM_FAILURE -> HttpStatus.BAD_GATEWAY;
            case UPSTREAM_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case PERSISTENCE_FAILURE -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }

    @Get("/history/{playerId}")
    public HttpResponse<List<MatchHistoryItemDto>> getMatchHistory(String playerId) {
        List<MatchHistoryItemDto> history = matchApplicationService.getMatchHistory(playerId).stream()
            .map(item -> new MatchHistoryItemDto(item.matchId(), item.mapName(), item.result(), item.deltaRR(), item.tierStatus()))
            .toList();
        return HttpResponse.ok(history);
    }
}
