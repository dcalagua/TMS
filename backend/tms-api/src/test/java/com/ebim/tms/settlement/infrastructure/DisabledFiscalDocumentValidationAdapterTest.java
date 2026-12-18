package com.ebim.tms.settlement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.settlement.application.port.FiscalDocumentValidationPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DisabledFiscalDocumentValidationAdapterTest {

    @Test
    @DisplayName("the disabled electronic validation never says valid")
    void validationIsNeverValid() {
        assertThat(new DisabledFiscalDocumentValidationAdapter().validate("EC", "0990004196001", "01",
                "001-001-000000123"))
                .isEqualTo(FiscalDocumentValidationPort.FiscalDocumentValidationStatus.EXTERNAL_DEPENDENCY);
    }
}
