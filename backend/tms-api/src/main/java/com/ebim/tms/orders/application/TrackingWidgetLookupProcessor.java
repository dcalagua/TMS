package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.TrackingWidget;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.orders.infrastructure.TrackingWidgetLockoutStore;
import com.ebim.tms.orders.infrastructure.TrackingWidgetRepository;
import com.ebim.tms.orders.infrastructure.TransportOrderRepository;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderNoticeContactPort;
import com.ebim.tms.shared.reference.TrackingLinkIssuerPort.IssuedLink;
import com.ebim.tms.shared.security.CompanyScope;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The scoped half of a tracking widget lookup (V86, ADR-029 addendum 2): everything after the widget key
 * resolved to a company.
 *
 * <p>A bean of its own, like {@link PublicTrackingProjector}, so its transaction - and its connection -
 * begins after {@code PublicTrackingAuthentication} is on the context: every statement runs as
 * {@code tms_app} bound to the widget's company, filtered by RLS as well as by its own predicates.
 *
 * <p>Answers empty for every failure instead of throwing, so the transaction <b>commits</b>: a wrong guess
 * must be counted even though the caller turns it into a 404.
 */
@Service
public class TrackingWidgetLookupProcessor {

    /** How many orders one typed number may mean (a number, or a reference shared by a few). */
    static final int MAX_CANDIDATES = 5;

    private final TrackingWidgetRepository widgets;
    private final TransportOrderRepository orders;
    private final TrackingWidgetLockoutStore lockouts;
    private final OrderNoticeContactPort orderContacts;
    private final DestinationLookupPort destinations;
    private final TrackingLinkService links;
    private final TrackingWidgetProperties properties;
    private final Clock clock;

    public TrackingWidgetLookupProcessor(TrackingWidgetRepository widgets, TransportOrderRepository orders,
            TrackingWidgetLockoutStore lockouts, OrderNoticeContactPort orderContacts,
            DestinationLookupPort destinations, TrackingLinkService links, TrackingWidgetProperties properties,
            Clock clock) {
        this.widgets = widgets;
        this.orders = orders;
        this.lockouts = lockouts;
        this.orderContacts = orderContacts;
        this.destinations = destinations;
        this.links = links;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * @return a fresh short-lived link for the one order whose consignee phone ends in {@code verification},
     *     or empty: widget off, no such order, wrong digits, order locked, no phone to check against
     */
    @Transactional
    public Optional<IssuedLink> lookup(CompanyScope scope, UUID widgetId, String orderNumber, String verification) {
        UUID companyId = scope.companyId();
        Optional<TrackingWidget> widget = widgets.findByIdAndCompanyId(widgetId, companyId)
                .filter(TrackingWidget::enabled);
        if (widget.isEmpty()) {
            return Optional.empty();
        }
        String typed = orderNumber.trim();
        List<TransportOrder> candidates = orders.findWidgetCandidates(companyId, typed.toUpperCase(Locale.ROOT),
                typed, PageRequest.of(0, MAX_CANDIDATES));
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        OffsetDateTime now = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);

        TransportOrder matched = null;
        List<UUID> guessedWrong = new ArrayList<>();
        for (TransportOrder candidate : candidates) {
            // A locked order is not even checked: the right digits do not open it before the lock ends.
            if (lockouts.lockedUntil(companyId, candidate.id(), now).isPresent()) {
                continue;
            }
            String phone = consigneePhone(companyId, candidate);
            if (matched == null && lastFourMatch(phone, verification)) {
                matched = candidate;
            } else {
                guessedWrong.add(candidate.id());
            }
        }
        if (matched == null) {
            for (UUID orderId : guessedWrong) {
                lockouts.recordMiss(companyId, orderId, now, properties.missWindow(), properties.maxMissesPerOrder(),
                        properties.lockDuration());
            }
            return Optional.empty();
        }
        lockouts.reset(companyId, matched.id(), now);
        return links.issueForWidget(companyId, matched.id(), properties.linkLifetime());
    }

    /** The order's consignee phone: the one named for it (V80), else the destination's contact (V75). */
    private String consigneePhone(UUID companyId, TransportOrder order) {
        Optional<String> named = orderContacts.orderPhone(companyId, order.id());
        if (named.isPresent()) {
            return named.get();
        }
        if (order.destinationId() == null) {
            return null;
        }
        MasterReference destination = destinations.findAllInCompany(Set.of(order.destinationId()), companyId)
                .get(order.destinationId());
        return destination == null ? null : destination.contactPhone();
    }

    /**
     * Whether the phone's last four digits are {@code verification}, compared in constant time. A phone with
     * fewer than four digits - or none - matches nothing.
     */
    static boolean lastFourMatch(String phone, String verification) {
        if (phone == null || verification == null || !verification.matches("^[0-9]{4}$")) {
            return false;
        }
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() < 4) {
            return false;
        }
        String lastFour = digits.substring(digits.length() - 4);
        return MessageDigest.isEqual(lastFour.getBytes(StandardCharsets.US_ASCII),
                verification.getBytes(StandardCharsets.US_ASCII));
    }
}
