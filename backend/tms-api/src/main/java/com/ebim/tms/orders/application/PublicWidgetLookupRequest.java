package com.ebim.tms.orders.application;

/**
 * What a customer types in the tracking widget (V86, ADR-029 addendum 2). Deliberately without bean
 * validation: a malformed value must get the same 404 as a wrong one, not a 400 that describes the field.
 *
 * @param orderNumber the order number TMS gave it, or the shipper's own reference
 * @param verification the last four digits of the consignee's phone
 * @param embedOrigin the origin of the page the widget is embedded in, as the widget page read it from
 *     {@code location.ancestorOrigins} (or the referrer); null when the page is not framed. A courtesy
 *     check against the widget's allowed origins, never a security boundary.
 */
public record PublicWidgetLookupRequest(String orderNumber, String verification, String embedOrigin) {

    @Override
    public String toString() {
        // The verification value is a secret of sorts: never in a log line.
        return "PublicWidgetLookupRequest[embedOrigin=" + embedOrigin + "]";
    }
}
