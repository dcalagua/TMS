package com.ebim.tms.shared.geocoding;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Nominatim adapter against a stand-in that answers {@code /search?format=jsonv2} the way
 * Nominatim 4.x does. No real Nominatim is contacted.
 */
class NominatimGeocodingAdapterTest {

    private static final String TWO_ROWS = """
            [
              {"place_id":1,"lat":"-12.0897000","lon":"-76.9714000","display_name":"Avenida Javier Prado Este 4200, Santiago de Surco, Lima, Perú",
               "place_rank":30,"category":"building","type":"yes","importance":0.2},
              {"place_id":2,"lat":"-12.1450000","lon":"-76.9910000","display_name":"Santiago de Surco, Lima, Perú",
               "place_rank":18,"category":"boundary","type":"administrative","importance":0.55}
            ]
            """;

    private HttpServer server;
    private final List<HttpExchange> seen = new CopyOnWriteArrayList<>();
    private final List<String> userAgents = new CopyOnWriteArrayList<>();
    private volatile Function<HttpExchange, String[]> reply = exchange -> new String[] {"200", TWO_ROWS};

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            seen.add(exchange);
            userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
            String[] answer = reply.apply(exchange);
            byte[] body = answer[1].getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(Integer.parseInt(answer[0]), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private NominatimGeocodingAdapter adapter(Duration minInterval, String countryCodes) {
        GeocodingProperties.Nominatim settings = new GeocodingProperties.Nominatim(
                "http://127.0.0.1:" + server.getAddress().getPort(), null, minInterval, Duration.ofSeconds(2),
                countryCodes, null);
        return new NominatimGeocodingAdapter(settings, HttpClient.newHttpClient(), JsonMapper.builder().build());
    }

    private static GeocodeQuery surco() {
        return new GeocodeQuery("Av. Javier Prado Este 4200", "Santiago de Surco", "Lima", "Lima", "PE");
    }

    @Test
    @DisplayName("candidates come back best first, with precision from place_rank and a confidence")
    void candidates() {
        GeocodeResult result = adapter(Duration.ZERO, null).geocode(surco(), 5);

        assertThat(result.status()).isEqualTo(GeocodeResult.Status.FOUND);
        assertThat(result.provider()).isEqualTo("NOMINATIM");
        assertThat(result.candidates()).hasSize(2);
        GeocodeCandidate best = result.candidates().get(0);
        assertThat(best.precision()).isEqualTo(GeoPrecision.ADDRESS);
        assertThat(best.latitude()).isEqualByComparingTo("-12.089700");
        assertThat(best.longitude()).isEqualByComparingTo("-76.971400");
        assertThat(best.label()).startsWith("Avenida Javier Prado Este 4200");
        assertThat(best.provider()).isEqualTo("NOMINATIM");
        GeocodeCandidate district = result.candidates().get(1);
        assertThat(district.precision()).isEqualTo(GeoPrecision.LOCALITY);
        // A district is less trusted than a building however "important" the district is.
        assertThat(best.confidence()).isGreaterThan(district.confidence());
    }

    @Test
    @DisplayName("the request is jsonv2, limited, in Spanish, filtered by the location's country, with a generic User-Agent")
    void requestShape() {
        adapter(Duration.ZERO, null).geocode(surco(), 3);

        HttpExchange exchange = seen.get(0);
        String query = URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
        assertThat(exchange.getRequestURI().getPath()).isEqualTo("/search");
        assertThat(query).contains("format=jsonv2", "limit=3", "accept-language=es", "countrycodes=pe");
        // "Lima, Lima" is said once, and the country travels as a name the geocoder can read.
        assertThat(query).contains("q=Av. Javier Prado Este 4200, Santiago de Surco, Lima, Perú");
        assertThat(userAgents.get(0)).isEqualTo("TMS-by-EBIM/1.0");
    }

    @Test
    @DisplayName("configured country codes win over the location's own country")
    void configuredCountryCodes() {
        adapter(Duration.ZERO, "pe, ec").geocode(surco(), 3);

        String query = URLDecoder.decode(seen.get(0).getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
        assertThat(query).contains("countrycodes=pe,ec");
    }

    @Test
    @DisplayName("an empty array is NOT_FOUND - write the address differently")
    void notFound() {
        reply = exchange -> new String[] {"200", "[]"};

        assertThat(adapter(Duration.ZERO, null).geocode(surco(), 5).status())
                .isEqualTo(GeocodeResult.Status.NOT_FOUND);
    }

    @Test
    @DisplayName("a refusal (429) or garbage is UNAVAILABLE, never an exception")
    void refused() {
        reply = exchange -> new String[] {"429", "Too many requests"};
        assertThat(adapter(Duration.ZERO, null).geocode(surco(), 5).status())
                .isEqualTo(GeocodeResult.Status.UNAVAILABLE);

        reply = exchange -> new String[] {"200", "<html>not json</html>"};
        assertThat(adapter(Duration.ZERO, null).geocode(surco(), 5).status())
                .isEqualTo(GeocodeResult.Status.UNAVAILABLE);
    }

    @Test
    @DisplayName("an unreachable server is UNAVAILABLE")
    void unreachable() {
        GeocodingProperties.Nominatim settings = new GeocodingProperties.Nominatim(
                "http://127.0.0.1:1", null, Duration.ZERO, Duration.ofMillis(500), null, null);
        NominatimGeocodingAdapter adapter =
                new NominatimGeocodingAdapter(settings, HttpClient.newHttpClient(), JsonMapper.builder().build());

        assertThat(adapter.geocode(surco(), 5).status()).isEqualTo(GeocodeResult.Status.UNAVAILABLE);
    }

    @Test
    @DisplayName("a country alone is not an address: nothing is asked")
    void notSearchable() {
        GeocodeResult result = adapter(Duration.ZERO, null).geocode(new GeocodeQuery(null, " ", null, null, "PE"), 5);

        assertThat(result.status()).isEqualTo(GeocodeResult.Status.NOT_FOUND);
        assertThat(seen).isEmpty();
    }

    @Test
    @DisplayName("requests are spaced by the minimum interval")
    void throttled() {
        NominatimGeocodingAdapter adapter = adapter(Duration.ofMillis(300), null);

        long started = System.nanoTime();
        adapter.geocode(surco(), 1);
        adapter.geocode(surco(), 1);
        adapter.geocode(surco(), 1);
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        assertThat(seen).hasSize(3);
        assertThat(elapsedMs).isGreaterThanOrEqualTo(600);
    }

    @Test
    @DisplayName("the public instance is never asked more than once a second, whatever is configured")
    void publicInstanceFloor() {
        GeocodingProperties.Nominatim settings =
                new GeocodingProperties.Nominatim(null, null, Duration.ZERO, null, null, null);

        assertThat(settings.baseUrl()).isEqualTo("https://nominatim.openstreetmap.org");
        assertThat(settings.minInterval()).isEqualTo(Duration.ofSeconds(1));
        assertThat(settings.userAgent()).isEqualTo("TMS-by-EBIM/1.0");

        GeocodingProperties.Nominatim selfHosted =
                new GeocodingProperties.Nominatim("http://nominatim.internal:8080/", null, Duration.ZERO, null, null, null);
        assertThat(selfHosted.minInterval()).isZero();
        assertThat(selfHosted.baseUrl()).isEqualTo("http://nominatim.internal:8080");
    }

    @Test
    @DisplayName("place_rank maps onto the four precision levels")
    void precisionForRank() {
        assertThat(NominatimGeocodingAdapter.precisionForRank(30)).isEqualTo(GeoPrecision.ADDRESS);
        assertThat(NominatimGeocodingAdapter.precisionForRank(26)).isEqualTo(GeoPrecision.STREET);
        assertThat(NominatimGeocodingAdapter.precisionForRank(20)).isEqualTo(GeoPrecision.LOCALITY);
        assertThat(NominatimGeocodingAdapter.precisionForRank(8)).isEqualTo(GeoPrecision.REGION);
    }

    @Test
    @DisplayName("the default provider answers nothing and calls nothing")
    void disabled() {
        GeocodingPort none = new DisabledGeocodingAdapter();

        assertThat(none.isAvailable()).isFalse();
        assertThat(none.geocode(surco(), 5).status()).isEqualTo(GeocodeResult.Status.UNAVAILABLE);
        assertThat(new GeocodingProperties(null, null, null, null).provider())
                .isEqualTo(GeocodingProperties.Provider.NONE);
    }
}
