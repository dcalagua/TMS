package com.ebim.tms.integration.connector.application;

import static com.ebim.tms.integration.connector.application.ConnectorJson.array;
import static com.ebim.tms.integration.connector.application.ConnectorJson.child;
import static com.ebim.tms.integration.connector.application.ConnectorJson.date;
import static com.ebim.tms.integration.connector.application.ConnectorJson.decimal;
import static com.ebim.tms.integration.connector.application.ConnectorJson.joined;
import static com.ebim.tms.integration.connector.application.ConnectorJson.text;
import static com.ebim.tms.integration.connector.application.ShopifyOrderMapper.firstNonNull;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import tools.jackson.databind.JsonNode;

/**
 * A SAP Business One marketing document read from Service Layer - a sales order ({@code Orders}) or a
 * delivery ({@code DeliveryNotes}) - as a {@link ConnectorOrder} (ADR-038 addendum, V92).
 *
 * <p>The input is the document {@link SapB1PollService} assembles and stores as the event payload, so a retry
 * maps exactly what was read:
 *
 * <pre>
 *   { "kind": "Orders" | "DeliveryNotes",
 *     "document": { DocEntry, DocNum, CardCode, CardName, NumAtCard, DocDate, DocDueDate, CreationDate,
 *                   UpdateDate, UpdateTime, DocumentStatus, Cancelled, ShipToCode, Address2,
 *                   AddressExtension: { ShipToStreet, ShipToStreetNo, ShipToBlock, ShipToBuilding, ShipToCity,
 *                                       ShipToZipCode, ShipToCounty, ShipToState, ShipToCountry },
 *                   DocumentLines: [ { LineNum, ItemCode, ItemDescription, Quantity, MeasureUnit, UoMCode,
 *                                      LineStatus } ] },
 *     "partner":  { CardCode, CardName, Phone1, Cellular, EmailAddress } }
 * </pre>
 *
 * <ul>
 *   <li>identity: {@code DocEntry}, the document's stable key, is the external id; {@code DocNum} (and the
 *       customer's own reference {@code NumAtCard}) is the number people use and the order's customer
 *       reference;</li>
 *   <li>status: {@code cancelled} when {@code Cancelled = tYES}, else {@code open} / {@code closed} from
 *       {@code DocumentStatus}; the connector's lists decide (defaults: open creates, cancelled holds);</li>
 *   <li>times: {@code UpdateDate} + {@code UpdateTime}, which B1 stores in the server's local time, read in
 *       the company's zone (they are only ever compared with each other);</li>
 *   <li>where: the ship-to address of the document ({@code AddressExtension}, the {@code ShipToCode} the
 *       salesperson chose on the business partner), named after the partner and its ship-to code;</li>
 *   <li>what: {@code DocumentLines} - {@code ItemCode} is the material code (a warehouse material profile with
 *       that code supplies weight and volume, ADR-022), {@code ItemDescription}, {@code Quantity}, the sales
 *       unit. On a sales order, a line already closed (fully delivered) does not travel;</li>
 *   <li>when: {@code DocDueDate} (the delivery date of a sales order).</li>
 * </ul>
 */
public final class SapB1DocumentMapper {

    public static final String DOCUMENT_ORDERS = "ORDERS";
    public static final String DOCUMENT_DELIVERY_NOTES = "DELIVERY_NOTES";

    private SapB1DocumentMapper() {
    }

    /** The Service Layer entity set of a configured document kind, which is also the event topic. */
    public static String entitySet(String document) {
        return DOCUMENT_DELIVERY_NOTES.equals(document) ? "DeliveryNotes" : "Orders";
    }

    public static ConnectorOrder map(JsonNode envelope, ZoneId zone) {
        JsonNode document = child(envelope, "document");
        String id = text(document, "DocEntry");
        if (id == null) {
            throw new InvalidRequestException("The SAP Business One document has no DocEntry.");
        }
        JsonNode partner = child(envelope, "partner");
        JsonNode ship = child(document, "AddressExtension");

        String status = "tYES".equalsIgnoreCase(text(document, "Cancelled")) ? "cancelled"
                : "bost_Close".equalsIgnoreCase(text(document, "DocumentStatus")) ? "closed" : "open";
        // On an open sales order a closed line was fully delivered already. A delivery's lines are what ships.
        boolean openSalesOrder = !"DeliveryNotes".equals(text(envelope, "kind")) && "open".equals(status);

        List<ConnectorOrder.Line> lines = new ArrayList<>();
        for (JsonNode line : array(document, "DocumentLines")) {
            BigDecimal quantity = decimal(line, "Quantity");
            if (quantity == null || quantity.signum() <= 0) {
                continue;
            }
            if (openSalesOrder && "bost_Close".equalsIgnoreCase(text(line, "LineStatus"))) {
                continue;
            }
            String sku = text(line, "ItemCode");
            if (sku == null) {
                sku = "SAPB1-" + id + "-" + firstNonNull(text(line, "LineNum"), String.valueOf(lines.size()));
            }
            lines.add(new ConnectorOrder.Line(sku, firstNonNull(text(line, "ItemDescription"), sku), quantity,
                    uom(firstNonNull(text(line, "MeasureUnit"), text(line, "UoMCode"))), null, null));
        }

        String partnerName = firstNonNull(text(partner, "CardName"), text(document, "CardName"),
                text(document, "CardCode"));
        String shipToCode = text(document, "ShipToCode");
        ConnectorOrder.Address address = ship == null ? null : new ConnectorOrder.Address(
                shipToCode == null ? partnerName : partnerName + " - " + shipToCode,
                joined(" ", text(ship, "ShipToStreet"), text(ship, "ShipToStreetNo")),
                joined(", ", text(ship, "ShipToBuilding"), text(ship, "ShipToBlock")),
                firstNonNull(text(ship, "ShipToCity"), text(ship, "ShipToCounty")),
                // ShipToState is a code ("15"); the county is the name a driver reads.
                firstNonNull(text(ship, "ShipToCounty"), text(ship, "ShipToState")),
                text(ship, "ShipToZipCode"),
                country(text(ship, "ShipToCountry")),
                null,
                null);

        String docNum = text(document, "DocNum");
        String customerReference = text(document, "NumAtCard");
        String number = docNum == null ? id : customerReference == null ? docNum : docNum + " (" + customerReference + ")";

        return new ConnectorOrder(
                id,
                number,
                false,
                status,
                at(firstNonNull(text(document, "CreationDate"), text(document, "DocDate")), null, zone),
                at(text(document, "UpdateDate"), text(document, "UpdateTime"), zone),
                date(text(document, "DocDueDate")),
                partnerName,
                firstNonNull(text(partner, "Cellular"), text(partner, "Phone1")),
                text(partner, "EmailAddress"),
                address,
                lines,
                null,
                text(document, "Comments"));
    }

    /**
     * The incremental cursor of a document: {@code 2026-11-28|15:05:47}. {@code UpdateTime} comes as
     * {@code "15:05:47"} (or {@code "15:05"}); a missing one is midnight, so the document is re-read rather
     * than skipped.
     */
    public static String cursorOf(JsonNode document) {
        LocalDate day = date(text(document, "UpdateDate"));
        if (day == null) {
            return null;
        }
        return day + "|" + time(text(document, "UpdateTime"));
    }

    static OffsetDateTime at(String day, String time, ZoneId zone) {
        LocalDate date = date(day);
        if (date == null) {
            return null;
        }
        return date.atTime(LocalTime.parse(time(time))).atZone(zone).toOffsetDateTime();
    }

    /** {@code "15:05:47"}, {@code "15:05"} or nothing -> {@code HH:mm:ss}. */
    private static String time(String value) {
        if (value == null || value.isBlank()) {
            return "00:00:00";
        }
        try {
            return HH_MM_SS.format(LocalTime.parse(value.strip()));
        } catch (DateTimeParseException unreadable) {
            return "00:00:00";
        }
    }

    private static final DateTimeFormatter HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** "PE" stays; anything that is not a two-letter code is left for the connector's default country. */
    private static String country(String value) {
        return value != null && value.strip().matches("[A-Za-z]{2}") ? value.strip().toUpperCase(Locale.ROOT) : null;
    }

    /** B1's sales unit name ("UND", "Caja x 12", "Manual" when the item has no unit group) -> a TMS unit code. */
    private static String uom(String name) {
        if (name == null || name.equalsIgnoreCase("Manual")) {
            return "UN";
        }
        String code = name.strip().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (code.isEmpty() || code.equals("UND") || code.equals("UNIDAD") || code.equals("UNIDADES")) {
            return "UN";
        }
        return code.length() > 16 ? code.substring(0, 16) : code;
    }
}
