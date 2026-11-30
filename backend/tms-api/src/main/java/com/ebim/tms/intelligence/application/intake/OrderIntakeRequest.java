package com.ebim.tms.intelligence.application.intake;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The text to read. A file the person uploads (.txt, .eml, .csv, .xlsx) is turned into text in the
 * browser - an .xlsx sheet as tab-separated rows - so the server reads one shape.
 *
 * @param source a hint about the text's shape; {@code null} = {@link OrderIntakeSource#TEXT}
 * @param fileName the uploaded file's name, for the model's context only; never stored
 */
public record OrderIntakeRequest(
        @NotBlank @Size(max = OrderIntakeRequest.MAX_TEXT, message = "must be at most 30000 characters") String text,
        OrderIntakeSource source,
        @Size(max = 255) String fileName) {

    public static final int MAX_TEXT = 30_000;
}
