package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Inject;
import org.jdbi.v3.core.Jdbi;

@Controller("/api/v1/health")
public class HealthController {

    private final Jdbi jdbi;

    @Inject
    public HealthController(Jdbi jdbi) {
        this.jdbi = jdbi;
    }

    @Get
    @ExecuteOn(TaskExecutors.BLOCKING)
    public HttpResponse<HealthResponse> health() {
        try {
            Integer result = jdbi.withHandle(handle ->
                handle.createQuery("SELECT 1").mapTo(Integer.class).one());
            if (Integer.valueOf(1).equals(result)) {
                return HttpResponse.ok(new HealthResponse("UP"));
            }
        } catch (RuntimeException ignored) {
            // Return an availability status without exposing database details.
        }
        return HttpResponse.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(new HealthResponse("DOWN"));
    }

    @Serdeable
    public record HealthResponse(String status) {}
}
