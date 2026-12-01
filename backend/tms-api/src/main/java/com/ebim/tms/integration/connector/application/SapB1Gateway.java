package com.ebim.tms.integration.connector.application;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * SAP Business One Service Layer as the connector uses it (ADR-038 addendum, V92):
 * {@code POST /b1s/v1/Login} with {@code CompanyDB}, {@code UserName} and {@code Password}, then requests
 * carrying the session cookie ({@code B1SESSION} and, behind Service Layer's load balancer, {@code ROUTEID}),
 * then {@code POST /b1s/v1/Logout}. Implemented by {@code infrastructure.ServiceLayerSapB1Gateway}; a test
 * replaces the server, never this interface's callers.
 *
 * <p>Paths are relative to {@code /b1s/v1/} and may carry an OData query as text
 * ({@code Orders?$filter=DocumentStatus eq 'bost_Open'}); the gateway encodes them. Everything is read-only
 * except {@link #patch}, the optional write-back of the tracking link into the document.
 */
public interface SapB1Gateway {

    /** Where and as whom. {@code tlsSha256}: the pinned certificate fingerprint, or null for the JDK trust store. */
    record Endpoint(String baseUrl, String companyDb, String username, String tlsSha256) {
    }

    /**
     * A logged-in session. It keeps the password so that an expired session (Service Layer answers 401 after
     * its idle timeout, 30 minutes by default) is renewed once, transparently, by the gateway.
     */
    final class Session {

        private final Endpoint endpoint;
        private final String password;
        private volatile String cookie;

        public Session(Endpoint endpoint, String password, String cookie) {
            this.endpoint = endpoint;
            this.password = password;
            this.cookie = cookie;
        }

        public Endpoint endpoint() {
            return endpoint;
        }

        public String password() {
            return password;
        }

        public String cookie() {
            return cookie;
        }

        public void renew(String newCookie) {
            this.cookie = newCookie;
        }

        @Override
        public String toString() {
            return "Session[" + endpoint.baseUrl() + ", db=" + endpoint.companyDb() + ", user=" + endpoint.username()
                    + ", password=<redacted>, cookie=<redacted>]";
        }
    }

    /** One page of an entity set and the link to the next one (null on the last page). */
    record Page(List<JsonNode> rows, String nextLink) {
    }

    /** @throws SapB1Exception when Service Layer is unreachable, refuses the login or answers an error */
    Session login(Endpoint endpoint, String password);

    /** {@code GET} of an entity-set query, at most {@code pageSize} rows ({@code Prefer: odata.maxpagesize}). */
    Page page(Session session, String pathAndQuery, int pageSize);

    /** {@code GET} of one entity or value ({@code Orders(15)?$select=Comments}). */
    JsonNode get(Session session, String pathAndQuery);

    /** {@code GET <EntitySet>/$count?$filter=...}. */
    int count(Session session, String pathAndQuery);

    /** {@code PATCH <path>} with a JSON body: only the fields named are changed. */
    void patch(Session session, String path, Map<String, Object> body);

    /** {@code POST Logout}; best effort, never throws. */
    void logout(Session session);

    /** A failure talking to Service Layer; its message is safe to show to the person who configured the connector. */
    class SapB1Exception extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public SapB1Exception(String message) {
            super(message);
        }

        public SapB1Exception(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
