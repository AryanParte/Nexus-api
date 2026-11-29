package dev.nexus.spike.provider;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"nexus.spike.database-url=", "nexus.spike.broken=false"})
class ProviderHttpTest {
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test void servesActualOrderAndUnknownOrderIs404() throws Exception {
        var response = get("/orders/42");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"totalCents\":1299"), response.body());
        assertEquals(404, get("/orders/missing").statusCode());
    }

    @Test void healthWorksWithoutDatabaseButDatabaseProbeDoesNotFakeSuccess() throws Exception {
        assertEquals(200, get("/spike/health").statusCode());
        assertEquals(503, get("/spike/database").statusCode());
    }
}
