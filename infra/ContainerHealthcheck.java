import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Runtime readiness probe without adding curl or a second language to the JRE image. */
public final class ContainerHealthcheck {
  public static void main(String[] args) {
    try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
      var request =
          HttpRequest.newBuilder(
                  URI.create(
                      args.length == 0
                          ? "http://127.0.0.1:9080/actuator/health/readiness"
                          : args[0]))
              .timeout(Duration.ofSeconds(3))
              .GET()
              .build();
      var response = client.send(request, HttpResponse.BodyHandlers.discarding());
      if (response.statusCode() != 200) System.exit(1);
    } catch (Exception failure) {
      System.exit(1);
    }
  }
}
