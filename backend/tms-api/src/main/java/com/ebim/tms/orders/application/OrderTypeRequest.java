package com.ebim.tms.orders.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * An order type (V94, ADR-042). {@code code} is what the ERP sends as {@code orderType};
 * {@code numberPrefix} formats the TMS order number - one letter, up to five more letters or digits,
 * and a hyphen, exactly like the company prefix of V34. {@code active} omitted keeps the current value
 * on update and means active on create.
 */
public record OrderTypeRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_-]{0,19}$",
                message = "must be 1-20 characters: letters, digits, underscore or hyphen") String code,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Pattern(regexp = "^[A-Za-z][A-Za-z0-9]{0,5}-$",
                message = "must be a letter, up to five letters or digits, and a hyphen, e.g. PV-") String numberPrefix,
        Boolean active) {
}
