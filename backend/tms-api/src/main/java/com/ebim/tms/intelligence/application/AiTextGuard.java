package com.ebim.tms.intelligence.application;

import java.util.regex.Pattern;

/**
 * The last check on model prose before a screen shows it (ADR-035 addendum "Evals and kill switches").
 * Every structured answer is already held to a schema; the free text <em>inside</em> it - a summary, a
 * reason, a driver's cleaned-up account - is not, and it was written by a model that read text other
 * people wrote (a pasted email, a carrier's invoice line, a spreadsheet header). An instruction hidden in
 * that text can at worst change the wording; this makes sure the wording cannot carry what no TMS screen
 * should ever show as AI text:
 *
 * <ul>
 *   <li>a link or an image to anywhere ({@code [x](https://...)}, {@code ![x](...)}, {@code https://...},
 *       {@code www....}): the links TMS shows are built by code, never written by a model;</li>
 *   <li>HTML tags and control characters;</li>
 *   <li>unbounded length.</li>
 * </ul>
 *
 * {@link #scrubContactData} additionally removes e-mail addresses and phone- or document-number-like
 * digit runs, for the places a model is told to leave them out (the driver's account) - and for what is
 * sent, where a feature does not need them.
 *
 * <p>Pure, deterministic and cheap: a repair, never a rejection.
 */
public final class AiTextGuard {

    /** What replaces a link the model wrote. */
    public static final String LINK_REMOVED = "[enlace omitido]";
    /** What replaces an e-mail address. */
    public static final String EMAIL_REMOVED = "[correo omitido]";
    /** What replaces a phone or document number. */
    public static final String NUMBER_REMOVED = "[número omitido]";

    private static final Pattern MARKDOWN_IMAGE = Pattern.compile("!\\[[^\\]]{0,500}\\]\\([^)]{0,2000}\\)");
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[([^\\]]{1,500})\\]\\([^)]{0,2000}\\)");
    private static final Pattern URL = Pattern.compile(
            "(?i)\\b(?:(?:https?|ftp|file|javascript|data):/?/?|www\\.)[^\\s<>()\\[\\]{}\"'`]+");
    private static final Pattern HTML_TAG = Pattern.compile("</?[a-zA-Z][a-zA-Z0-9-]{0,20}(?:\\s[^<>]{0,300})?/?>");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]|[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]");
    private static final Pattern EMAIL = Pattern.compile("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}.-]+\\.[\\p{L}]{2,}");
    /** International phones, written with their "+" country code. */
    private static final Pattern INTERNATIONAL_PHONE = Pattern.compile("\\+\\d{1,3}(?:[\\s.-]?\\d){6,13}(?!\\d)");
    /** Seven or more digits, optionally grouped by single spaces, dots or dashes: phones and id/document numbers. */
    private static final Pattern LONG_DIGIT_RUN = Pattern.compile("(?<![\\d,])\\d(?:[\\s.-]?\\d){6,}(?![\\d,])");

    private AiTextGuard() {
    }

    /**
     * Model prose made safe to show: links and images out (the visible text of a link stays), HTML tags
     * and control characters out, whitespace tidied line by line, at most {@code maxChars}.
     *
     * @return {@code null} for {@code null}; may be empty
     */
    public static String clean(String text, int maxChars) {
        if (text == null) {
            return null;
        }
        String value = CONTROL.matcher(text).replaceAll("");
        value = MARKDOWN_IMAGE.matcher(value).replaceAll("");
        value = MARKDOWN_LINK.matcher(value).replaceAll("$1");
        value = URL.matcher(value).replaceAll(LINK_REMOVED);
        value = HTML_TAG.matcher(value).replaceAll("");
        value = value.replaceAll("[ \\t]+", " ").replaceAll(" *\\n *", "\n").replaceAll("\\n{3,}", "\n\n").strip();
        if (maxChars > 0 && value.length() > maxChars) {
            value = value.substring(0, maxChars).strip();
        }
        return value;
    }

    /** True when {@link #clean} would remove a link, an image or a tag: the model wrote something it was told not to. */
    public static boolean containsLinkOrMarkup(String text) {
        return text != null && (MARKDOWN_IMAGE.matcher(text).find() || MARKDOWN_LINK.matcher(text).find()
                || URL.matcher(text).find() || HTML_TAG.matcher(text).find());
    }

    /** E-mail addresses and phone / document numbers (7+ digits) replaced by a placeholder. */
    public static String scrubContactData(String text) {
        if (text == null) {
            return null;
        }
        String value = EMAIL.matcher(text).replaceAll(EMAIL_REMOVED);
        value = INTERNATIONAL_PHONE.matcher(value).replaceAll(NUMBER_REMOVED);
        return LONG_DIGIT_RUN.matcher(value).replaceAll(NUMBER_REMOVED);
    }

    /**
     * E-mail addresses and "+"-prefixed international phones replaced by a stable pseudonym per distinct
     * value ({@code [contacto 1]}, {@code [contacto 2]}...): for text whose other long numbers are the
     * point (an order's PO number, a SKU, a RUC on a pasted order) and whose senders must still be told
     * apart (two customers in one WhatsApp export), but whose contact data the reader does not need.
     */
    public static String pseudonymizeContacts(String text) {
        if (text == null) {
            return null;
        }
        java.util.Map<String, String> aliases = new java.util.LinkedHashMap<>();
        String value = replaceEach(EMAIL, text, aliases);
        return replaceEach(INTERNATIONAL_PHONE, value, aliases);
    }

    private static String replaceEach(Pattern pattern, String text, java.util.Map<String, String> aliases) {
        java.util.regex.Matcher matcher = pattern.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group().replaceAll("[\\s.-]", "").toLowerCase(java.util.Locale.ROOT);
            String alias = aliases.computeIfAbsent(key, ignored -> "[contacto " + (aliases.size() + 1) + "]");
            matcher.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(alias));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
