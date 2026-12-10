package ua.cdu.edu.fotius.fspm.valorant.analytics;

import io.micronaut.http.HttpStatus;
import org.jdbi.v3.core.ConnectionFactory;
import org.jdbi.v3.core.Jdbi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest.HealthController;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HealthControllerTest {

    @Test
    @DisplayName("GIVEN PostgreSQL query fails WHEN health is requested THEN returns 503 DOWN without database details")
    void returnsDownWhenDatabaseQueryFails() {
        Jdbi jdbi = Jdbi.create((ConnectionFactory) () -> {
            throw new java.sql.SQLException("password=secret; connection refused");
        });

        var response = new HealthController(jdbi).health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatus());
        assertEquals(new HealthController.HealthResponse("DOWN"), response.body());
    }
}
