package com.ebim.tms.intelligence.application;

import java.util.Objects;
import java.util.Set;

/**
 * One block of the user turn sent to the model. Text today; images and PDFs are part of the type
 * now so that the features that need them (proof-of-delivery photos, received carrier documents)
 * change no signature - they only build a different block.
 *
 * <p>{@code toString} never prints a payload: a base64 photo in a log line is both noise and a copy
 * of tenant evidence outside its store.
 */
public sealed interface AiContent {

    Set<String> IMAGE_MEDIA_TYPES = Set.of("image/jpeg", "image/png", "image/gif", "image/webp");

    static AiContent text(String text) {
        return new Text(text);
    }

    static AiContent image(String mediaType, String base64Data) {
        return new Image(mediaType, base64Data);
    }

    static AiContent pdf(String base64Data, String title) {
        return new Pdf(base64Data, title);
    }

    record Text(String text) implements AiContent {
        public Text {
            Objects.requireNonNull(text, "text");
        }

        @Override
        public String toString() {
            return "Text[" + text.length() + " chars]";
        }
    }

    record Image(String mediaType, String base64Data) implements AiContent {
        public Image {
            if (!IMAGE_MEDIA_TYPES.contains(mediaType)) {
                throw new IllegalArgumentException("unsupported image media type: " + mediaType);
            }
            Objects.requireNonNull(base64Data, "base64Data");
        }

        @Override
        public String toString() {
            return "Image[" + mediaType + ", " + base64Data.length() + " base64 chars]";
        }
    }

    record Pdf(String base64Data, String title) implements AiContent {
        public Pdf {
            Objects.requireNonNull(base64Data, "base64Data");
        }

        @Override
        public String toString() {
            return "Pdf[" + base64Data.length() + " base64 chars]";
        }
    }
}
