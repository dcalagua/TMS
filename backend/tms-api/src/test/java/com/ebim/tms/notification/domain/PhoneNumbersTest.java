package com.ebim.tms.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PhoneNumbersTest {

    @Test
    @DisplayName("office-typed phones become E.164 with the company's country, trunk zero and extension dropped")
    void normalises() {
        assertThat(PhoneNumbers.toE164("987 654 321", "PE")).contains("+51987654321");
        assertThat(PhoneNumbers.toE164("+51 987-654-321", "EC")).contains("+51987654321");
        assertThat(PhoneNumbers.toE164("0991234567", "EC")).contains("+593991234567");
        assertThat(PhoneNumbers.toE164("+593 4 2690-100 ext. 12", "PE")).contains("+59342690100");
        assertThat(PhoneNumbers.toE164("0051 (987) 654 321", "EC")).contains("+51987654321");
        assertThat(PhoneNumbers.toE164("51987654321", "PE")).contains("+51987654321");
    }

    @Test
    @DisplayName("what cannot be a number is refused, never guessed")
    void refuses() {
        assertThat(PhoneNumbers.toE164(null, "PE")).isEmpty();
        assertThat(PhoneNumbers.toE164("   ", "PE")).isEmpty();
        assertThat(PhoneNumbers.toE164("12", "PE")).isEmpty();
        assertThat(PhoneNumbers.toE164("987654321", "ZZ")).isEmpty();
        assertThat(PhoneNumbers.toE164("+1234567890123456", "PE")).isEmpty();
    }

    @Test
    @DisplayName("a masked phone keeps the country code and the last three digits only")
    void masks() {
        assertThat(PhoneNumbers.mask("+51987654321")).isEqualTo("+51 ••••••321");
        assertThat(PhoneNumbers.mask("+593991234567")).isEqualTo("+593 ••••••567");
        assertThat(PhoneNumbers.mask(null)).isNull();
    }
}
