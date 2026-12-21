package com.ebim.tms.rates.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.rates.application.port.RateCardStorePort;
import com.ebim.tms.rates.domain.RateCard;
import com.ebim.tms.rates.domain.RateCardScope;
import com.ebim.tms.rates.domain.RateComponents;
import com.ebim.tms.shared.reference.CarrierQuote;
import com.ebim.tms.shared.reference.CostableTrip;
import com.ebim.tms.shared.reference.RouteTemplateLookupPort;
import com.ebim.tms.shared.reference.TripCostingLookupPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * When a quote says it is incomplete. The planner is warned beside the total whenever it does, so the
 * mark has to mean "a datum is missing and somebody can fix it", not "this is an estimate".
 */
class CarrierQuotationServiceTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID CARRIER = UUID.randomUUID();
    private static final LocalDate DATE = LocalDate.of(2026, 12, 21);

    private final RateCardStorePort cards = mock(RateCardStorePort.class);
    private final CarrierQuotationService service = new CarrierQuotationService(cards,
            mock(RouteTemplateLookupPort.class), mock(TripCostingLookupPort.class));

    @Test
    @DisplayName("a per-kilometre card quoted without a distance is incomplete, and keeps the price it could work out")
    void missingDistance() {
        charging(new RateComponents(new BigDecimal("120.00"), new BigDecimal("0.8500"), null, null, null, null));

        CarrierQuote quote = quoteOver(null);

        assertThat(quote.estimated()).isTrue();
        assertThat(quote.amount()).isEqualByComparingTo("120.00");
    }

    @Test
    @DisplayName("the same card quoted with its distance is complete")
    void knownDistance() {
        charging(new RateComponents(new BigDecimal("120.00"), new BigDecimal("0.8500"), null, null, null, null));

        CarrierQuote quote = quoteOver(new BigDecimal("100"));

        assertThat(quote.estimated()).isFalse();
        assertThat(quote.amount()).isEqualByComparingTo("205.00");
    }

    @Test
    @DisplayName("a waiting charge does not make a quote incomplete: no estimate can know the detention")
    void waitingIsNotAGap() {
        charging(new RateComponents(new BigDecimal("120.00"), null, null, null, null, null, null, null,
                new BigDecimal("35.00"), null, null, null, null));

        CarrierQuote quote = quoteOver(new BigDecimal("100"));

        assertThat(quote.estimated()).isFalse();
        assertThat(quote.amount()).isEqualByComparingTo("120.00");
    }

    private void charging(RateComponents components) {
        RateCard card = new RateCard(COMPANY, "RC-1", "Card", CARRIER, RateCardScope.CARRIER, null, null, null,
                "PEN", DATE.minusDays(30), null, components, UUID.randomUUID());
        when(cards.findByCompanyIdAndCarrierIdAndActiveTrue(COMPANY, CARRIER)).thenReturn(List.of(card));
    }

    private CarrierQuote quoteOver(BigDecimal distanceKm) {
        CostableTrip proposal = new CostableTrip(null, COMPANY, null, DATE, CARRIER, null, null, null,
                BigDecimal.valueOf(1000), BigDecimal.valueOf(10), BigDecimal.valueOf(8), true, null, 2);
        return service.quoteWithKnownDistance(COMPANY, proposal, CARRIER, distanceKm).orElseThrow();
    }
}
