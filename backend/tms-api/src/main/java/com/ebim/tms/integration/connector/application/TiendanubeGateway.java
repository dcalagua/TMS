package com.ebim.tms.integration.connector.application;

import java.util.List;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * The Tiendanube / Nuvemshop REST API as the connector uses it (ADR-038 addendum, V92). Its webhooks carry
 * only ids, so the order itself is read here, with the store's access token:
 * {@code GET {api}/{store_id}/orders/{id}}, header {@code Authentication: bearer <token>} (Tiendanube's own
 * spelling, not {@code Authorization}) and a {@code User-Agent} naming the app, which Tiendanube requires.
 *
 * <p>Implemented by {@code infrastructure.HttpTiendanubeGateway}; the API base is deployment configuration
 * ({@code tms.connectors.tiendanube.api-base-url}), never a tenant's input. Read-only: TMS writes nothing to
 * Tiendanube.
 */
public interface TiendanubeGateway {

    /**
     * @return the order, or empty when Tiendanube answers 404 (deleted, or not this store's)
     * @throws TiendanubeException when the API is unreachable, refuses the token or answers an error
     */
    Optional<JsonNode> order(String storeId, String orderId, String accessToken);

    /** The webhooks registered on the store ({@code GET {api}/{store_id}/webhooks}): {@code {id, event, url}}. */
    List<JsonNode> webhooks(String storeId, String accessToken);

    /** A failure talking to Tiendanube; its message is safe to show to the person who configured the connector. */
    class TiendanubeException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public TiendanubeException(String message) {
            super(message);
        }

        public TiendanubeException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
