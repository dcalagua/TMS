-- ===========================================================================
-- V100 - The SAP Business One document of a connector, in a CHECK of its own
-- ===========================================================================
--
-- V92 already constrains tms.order_connector.sapb1_document, inside
-- ck_order_connector_sapb1: a rule over several columns that also says which connector
-- type carries which settings. The column is now mapped as a Java enum
-- (com.ebim.tms.integration.domain.connector.SapB1Document), and PersistedEnumConstraintTest
-- compares an enum's vocabulary only with a single-column CHECK, because the list of a
-- compound rule cannot be read back without interpreting the rule.
--
-- So the vocabulary is stated once more on its own, as V59 did for
-- transport_order_line.physical_source. Nothing new is refused: every stored row already
-- satisfies ck_order_connector_sapb1, which keeps deciding when the column may be null.

ALTER TABLE tms.order_connector
    ADD CONSTRAINT ck_order_connector_sapb1_document_value CHECK (
        sapb1_document IS NULL OR sapb1_document IN ('ORDERS', 'DELIVERY_NOTES'));
