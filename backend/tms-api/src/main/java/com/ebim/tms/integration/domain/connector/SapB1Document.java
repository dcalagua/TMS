package com.ebim.tms.integration.domain.connector;

/** Which SAP Business One documents a connector reads ({@code ck_order_connector_sapb1_document_value}, V100). */
public enum SapB1Document {
    ORDERS("Orders"),
    DELIVERY_NOTES("DeliveryNotes");

    private final String entitySet;

    SapB1Document(String entitySet) {
        this.entitySet = entitySet;
    }

    /** The Service Layer entity set, which is also the event topic. */
    public String entitySet() {
        return entitySet;
    }
}
