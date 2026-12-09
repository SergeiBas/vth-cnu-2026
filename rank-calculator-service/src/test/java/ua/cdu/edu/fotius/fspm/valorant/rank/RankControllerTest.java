package ua.cdu.edu.fotius.fspm.valorant.rank;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.rank.infrastructure.rest.HealthController;

import static org.junit.jupiter.api.Assertions.assertEquals;

@MicronautTest
class RankControllerTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    @DisplayName("WHEN health is requested THEN 200 UP confirms the stateless service is available")
    void testHealthEndpointReturns200() {
        var response = client.toBlocking().exchange(
            HttpRequest.GET("/api/v1/health"),
            HealthController.HealthResponse.class
        );

        assertEquals(HttpStatus.OK, response.getStatus());
        assertEquals("UP", response.body().status());
    }
}
