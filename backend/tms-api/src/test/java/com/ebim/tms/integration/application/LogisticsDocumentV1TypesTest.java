package com.ebim.tms.integration.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.reference.LogisticsDocumentType;
import jakarta.validation.constraints.Pattern;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The document types TMS accepts from the ERP are the ones it can read back: a type stored but missing from
 * {@link LogisticsDocumentType} would turn the order's documents into an error.
 */
class LogisticsDocumentV1TypesTest {

    @Test
    @DisplayName("the integration API accepts exactly the types of the enum the documents are read with")
    void acceptsExactlyTheTypesThatCanBeReadBack() throws NoSuchFieldException {
        String accepted = LogisticsDocumentV1.class.getDeclaredField("documentType").getAnnotation(Pattern.class)
                .regexp();

        assertThat(accepted.replaceAll("[\\^$()]", "").split("\\|"))
                .containsExactlyInAnyOrder(Arrays.stream(LogisticsDocumentType.values()).map(Enum::name)
                        .toArray(String[]::new));
    }
}
