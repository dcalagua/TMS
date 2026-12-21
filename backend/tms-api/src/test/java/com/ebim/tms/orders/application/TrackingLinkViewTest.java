package com.ebim.tms.orders.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.orders.application.TrackingLinkView.IssuedFor;
import com.ebim.tms.orders.application.TrackingLinkView.State;
import com.ebim.tms.orders.domain.TrackingLink;
import com.ebim.tms.orders.domain.TrackingToken;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A tracking link as the office reads it (ADR-029): who asked for it, and whether it still works. */
class TrackingLinkViewTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 21, 10, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime EXPIRES = NOW.plusDays(30);

    @Test
    @DisplayName("says who asked for the link, and names no author when TMS issued it itself")
    void saysWhoAskedForTheLink() {
        UUID company = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        UUID author = UUID.randomUUID();
        TrackingLinkView office = view(
                TrackingLink.issue(company, order, TrackingToken.generate(), NOW, EXPIRES, author), NOW);
        TrackingLinkView notification = view(
                TrackingLink.issueForNotification(company, order, TrackingToken.generate(), NOW, EXPIRES), NOW);
        TrackingLinkView widget = view(
                TrackingLink.issueForWidget(company, order, TrackingToken.generate(), NOW, EXPIRES), NOW);

        assertThat(office.issuedFor()).isEqualTo(IssuedFor.OFFICE);
        assertThat(office.createdBy()).isEqualTo(author);
        assertThat(notification.issuedFor()).isEqualTo(IssuedFor.CUSTOMER_NOTIFICATION);
        assertThat(notification.createdBy()).isNull();
        assertThat(widget.issuedFor()).isEqualTo(IssuedFor.WIDGET);
        assertThat(widget.createdBy()).isNull();
    }

    @Test
    @DisplayName("is active until its effective expiry, and revoked whatever the date")
    void judgesTheStateAgainstTheEffectiveExpiry() {
        TrackingLink link = TrackingLink.issue(UUID.randomUUID(), UUID.randomUUID(), TrackingToken.generate(), NOW,
                EXPIRES, UUID.randomUUID());

        assertThat(view(link, NOW).state()).isEqualTo(State.ACTIVE);
        assertThat(view(link, EXPIRES).state()).isEqualTo(State.EXPIRED);
        link.revoke("sent to the wrong customer", UUID.randomUUID(), NOW);
        assertThat(view(link, NOW).state()).isEqualTo(State.REVOKED);
    }

    private static TrackingLinkView view(TrackingLink link, OffsetDateTime now) {
        return TrackingLinkView.of(link, EXPIRES, now);
    }
}
