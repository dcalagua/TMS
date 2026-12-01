package com.ebim.tms.intelligence.application;

import jakarta.validation.constraints.NotNull;

/** Turns AI assistance on or off for the selected company. */
public record AiSettingsRequest(@NotNull(message = "is required") Boolean aiEnabled) {
}
