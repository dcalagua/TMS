package com.ebim.tms.integration.connector.application;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Odoo's external API as the connector uses it (ADR-038): JSON-RPC at {@code <base>/jsonrpc},
 * {@code common.authenticate} once per poll, then {@code object.execute_kw}. Implemented by
 * {@code infrastructure.JsonRpcOdooGateway}; a test replaces the server, never this interface's callers.
 *
 * <p>Everything here is read-only except {@link #postNote}, the optional write-back (a chatter note on
 * the delivery). TMS never writes a field of an Odoo record.
 */
public interface OdooGateway {

    /** An authenticated session: the user id {@code common.authenticate} returned, and the key to repeat. */
    record Session(String baseUrl, String database, int uid, String apiKey) {

        @Override
        public String toString() {
            return "Session[" + baseUrl + ", db=" + database + ", uid=" + uid + ", key=<redacted>]";
        }
    }

    /** @throws OdooException when the server is unreachable, answers an error, or refuses the login */
    Session authenticate(String baseUrl, String database, String username, String apiKey);

    /** {@code execute_kw(model, 'search_read', [domain], {fields, order, limit})}. */
    List<JsonNode> searchRead(Session session, String model, List<Object> domain, List<String> fields, String order,
            Integer limit);

    /** {@code execute_kw(model, 'read', [ids], {fields})}. */
    List<JsonNode> read(Session session, String model, List<Integer> ids, List<String> fields);

    /** {@code execute_kw(model, 'search_count', [domain])}. */
    int searchCount(Session session, String model, List<Object> domain);

    /** {@code execute_kw(model, 'message_post', [[id]], {body, message_type: comment, subtype_xmlid: mail.mt_note})}. */
    void postNote(Session session, String model, int id, String htmlBody);

    /** A failure talking to Odoo; its message is safe to show to the person who configured the connector. */
    class OdooException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public OdooException(String message) {
            super(message);
        }

        public OdooException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** A JSON-RPC {@code kwargs} map, kept ordered. */
    static Map<String, Object> kwargs(Object... pairs) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
