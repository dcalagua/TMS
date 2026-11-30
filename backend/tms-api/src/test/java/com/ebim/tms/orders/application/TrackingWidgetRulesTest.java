package com.ebim.tms.orders.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.orders.domain.TrackingWidget;
import com.ebim.tms.orders.domain.WidgetOrigins;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The pure rules of the tracking widget (V86, ADR-029 addendum 2): origins, the four digits, the origin check. */
class TrackingWidgetRulesTest {

    private static final List<String> SHOP = List.of("https://shop.example.pe");
    private static final List<String> TMS = List.of("https://tms.example.com");

    @Test
    @DisplayName("origins: https only (http for localhost), canonical, no path, no wildcard, no credentials")
    void origins() {
        assertThat(WidgetOrigins.normalize("https://Shop.Example.pe/")).contains("https://shop.example.pe");
        assertThat(WidgetOrigins.normalize("https://shop.example.pe:443")).contains("https://shop.example.pe");
        assertThat(WidgetOrigins.normalize("https://shop.example.pe:8443")).contains("https://shop.example.pe:8443");
        assertThat(WidgetOrigins.normalize("http://localhost:3000")).contains("http://localhost:3000");
        assertThat(WidgetOrigins.normalize("http://shop.example.pe")).isEmpty();
        assertThat(WidgetOrigins.normalize("https://*.example.pe")).isEmpty();
        assertThat(WidgetOrigins.normalize("https://shop.example.pe/tienda")).isEmpty();
        assertThat(WidgetOrigins.normalize("https://user:pw@shop.example.pe")).isEmpty();
        assertThat(WidgetOrigins.normalize("shop.example.pe")).isEmpty();
        assertThat(WidgetOrigins.normalize("javascript:alert(1)")).isEmpty();
        assertThat(WidgetOrigins.normalize("")).isEmpty();
        assertThat(WidgetOrigins.normalize(null)).isEmpty();
    }

    @Test
    @DisplayName("the office's origin list is de-duplicated and refused whole when one entry is not an origin")
    void originList() {
        assertThat(TrackingWidgetService.normalizeOrigins(List.of("https://shop.example.pe",
                "https://SHOP.example.pe/", " ", "http://localhost:3000")))
                .containsExactly("https://shop.example.pe", "http://localhost:3000");
        assertThat(TrackingWidgetService.normalizeOrigins(null)).isEmpty();
        assertThatThrownBy(() -> TrackingWidgetService.normalizeOrigins(List.of("https://ok.pe", "ftp://bad.pe")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("ftp://bad.pe");
        String[] many = new String[21];
        Arrays.setAll(many, i -> "https://shop" + i + ".example.pe");
        assertThatThrownBy(() -> TrackingWidgetService.normalizeOrigins(List.of(many)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("the last four digits of the consignee's phone, whatever its formatting; nothing else matches")
    void lastFour() {
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("987 654 321", "4321")).isTrue();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("987 654 321", "7654")).isFalse();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("987 654 321", " 4321")).isFalse();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("+51 (1) 555-0199", "0199")).isTrue();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("+51 (1) 555-0199", "199")).isFalse();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("+51 (1) 555-0199", "01990")).isFalse();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("+51 (1) 555-0199", "01a9")).isFalse();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch("123", "0123")).isFalse();
        assertThat(TrackingWidgetLookupProcessor.lastFourMatch(null, "0000")).isFalse();
    }

    @Test
    @DisplayName("origin check: a framed page must be on the list; a direct call too, unless it is the TMS frontend")
    void originCheck() {
        assertThat(TrackingWidgetLookupService.originAllowed(SHOP, TMS, "https://tms.example.com", SHOP.getFirst()))
                .isTrue();
        assertThat(TrackingWidgetLookupService.originAllowed(SHOP, TMS, "https://tms.example.com",
                "https://evil.example.com")).isFalse();
        assertThat(TrackingWidgetLookupService.originAllowed(SHOP, TMS, "https://tms.example.com", null)).isTrue();
        assertThat(TrackingWidgetLookupService.originAllowed(SHOP, TMS, "https://shop.example.pe", null)).isTrue();
        assertThat(TrackingWidgetLookupService.originAllowed(SHOP, TMS, "https://evil.example.com", null)).isFalse();
        assertThat(TrackingWidgetLookupService.originAllowed(List.of(), TMS, null, null)).isTrue();
        // Framed by an origin the widget page could not establish: it reports "null", which never passes.
        assertThat(TrackingWidgetLookupService.originAllowed(SHOP, TMS, "https://tms.example.com", "null")).isFalse();
        assertThat(TrackingWidgetLookupService.originAllowed(List.of(), TMS, null, SHOP.getFirst())).isFalse();
    }

    @Test
    @DisplayName("a widget key is wk_ and 24 letters or digits, fresh each time")
    void keys() {
        String key = TrackingWidget.newKey();
        assertThat(TrackingWidget.isWellFormedKey(key)).isTrue();
        assertThat(TrackingWidget.newKey()).isNotEqualTo(key);
        assertThat(TrackingWidget.isWellFormedKey("wk_short")).isFalse();
        assertThat(TrackingWidget.isWellFormedKey("wk_" + "a".repeat(23) + "-")).isFalse();
        assertThat(TrackingWidget.isWellFormedKey(null)).isFalse();
    }
}
