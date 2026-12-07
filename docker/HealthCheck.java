import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;

/**
 * Container health probe used by the Dockerfile HEALTHCHECK.
 * Uses only java.base so it works on a minimal JRE image without curl or wget.
 * Exits 0 when the actuator health endpoint returns HTTP 200 (status UP), otherwise 1.
 */
public final class HealthCheck {

    private static final String DEFAULT_URL = "http://localhost:8081/mymoney/actuator/health";
    private static final int TIMEOUT_MILLIS = 3000;

    private HealthCheck() {
    }

    public static void main(String[] args) {
        String url = args.length > 0 ? args[0] : System.getenv().getOrDefault("HEALTHCHECK_URL", DEFAULT_URL);
        try {
            HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            connection.setRequestProperty("Accept", "application/json");
            int status = connection.getResponseCode();
            InputStream body = status < 400 ? connection.getInputStream() : connection.getErrorStream();
            if (body != null) {
                try (body) {
                    System.out.println(new String(body.readAllBytes()));
                }
            }
            connection.disconnect();
            System.exit(status == HttpURLConnection.HTTP_OK ? 0 : 1);
        } catch (Exception e) {
            System.err.println("Health check failed: " + e);
            System.exit(1);
        }
    }
}
