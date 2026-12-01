package com.ebim.tms.shared.io;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Security review 2026-11-30, NS-08: a tenant-chosen server cannot flood the heap or hold the poller. */
class BoundedHttpTest {

    private HttpServer server;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/small", exchange -> {
            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/huge", exchange -> {
            exchange.sendResponseHeaders(200, 0); // chunked, no declared length
            try (OutputStream out = exchange.getResponseBody()) {
                byte[] chunk = new byte[64 * 1024];
                for (int i = 0; i < 64; i++) { // 4 MB
                    out.write(chunk);
                }
            } catch (IOException clientWentAway) {
                // expected once the reader gives up
            }
        });
        server.createContext("/drip", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                for (int i = 0; i < 50; i++) {
                    out.write('x');
                    out.flush();
                    Thread.sleep(100);
                }
            } catch (IOException | InterruptedException clientWentAway) {
                // expected once the reader gives up
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpRequest get(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path))
                .timeout(Duration.ofSeconds(5)).build();
    }

    @Test
    @DisplayName("a body within the limit is read as text")
    void smallBodyIsRead() throws Exception {
        assertThat(BoundedHttp.sendForString(client, get("/small"), 1024, Duration.ofSeconds(5)).body())
                .isEqualTo("{\"ok\":true}");
    }

    @Test
    @DisplayName("a body past the limit is refused, not buffered")
    void hugeBodyIsRefused() {
        assertThatThrownBy(() -> BoundedHttp.sendForString(client, get("/huge"), 1024 * 1024, Duration.ofSeconds(10)))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("exceeds");
    }

    @Test
    @DisplayName("a body that drips past the deadline is abandoned, though headers came at once")
    void slowBodyTimesOut() {
        assertThatThrownBy(() -> BoundedHttp.sendForString(client, get("/drip"), 1024 * 1024, Duration.ofMillis(800)))
                .isInstanceOf(HttpTimeoutException.class);
    }
}
