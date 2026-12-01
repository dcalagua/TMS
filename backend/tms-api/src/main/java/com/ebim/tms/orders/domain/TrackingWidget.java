package com.ebim.tms.orders.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * A company's embeddable tracking widget (V86, ADR-029 addendum 2): the shipper pastes a snippet carrying
 * {@link #widgetKey()} on its own website, and its customers look an order up by its number and the last
 * four digits of the consignee's phone.
 *
 * <p>The key is a <b>public identifier</b>, printed in the page source of every site that embeds it. It
 * names the company and nothing more; it opens nothing. What protects an order is the verification value,
 * the rate limits and the per-order lockout.
 */
@Entity
@Table(name = "tracking_widget")
public class TrackingWidget {

    public static final String DEFAULT_THEME_COLOR = "#1565C0";
    public static final int MAX_ORIGINS = 20;

    private static final String KEY_PREFIX = "wk_";
    private static final int KEY_LENGTH = 24;
    private static final char[] ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "widget_key", nullable = false)
    private String widgetKey;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "allowed_origins", nullable = false, columnDefinition = "text[]")
    private String[] allowedOrigins = new String[0];

    @Column(name = "theme_color", nullable = false)
    private String themeColor = DEFAULT_THEME_COLOR;

    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected TrackingWidget() {
        // JPA
    }

    /** A new, disabled widget with a fresh key. */
    public static TrackingWidget create(UUID companyId, UUID actorId, OffsetDateTime at) {
        TrackingWidget widget = new TrackingWidget();
        widget.companyId = Objects.requireNonNull(companyId, "companyId");
        widget.widgetKey = newKey();
        widget.createdAt = at;
        widget.updatedAt = at;
        widget.createdBy = actorId;
        widget.updatedBy = actorId;
        return widget;
    }

    /** {@code wk_} and 24 random letters and digits: about 143 bits, unguessable though not secret. */
    public static String newKey() {
        StringBuilder key = new StringBuilder(KEY_PREFIX);
        for (int i = 0; i < KEY_LENGTH; i++) {
            key.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        return key.toString();
    }

    /** Whether a string has the shape of a key - checked before any database work. */
    public static boolean isWellFormedKey(String candidate) {
        return candidate != null && candidate.matches("^wk_[A-Za-z0-9]{24}$");
    }

    /** The caller has normalised the origins and checked the colour. */
    public void configure(boolean enabled, List<String> allowedOrigins, String themeColor, UUID actorId,
            OffsetDateTime at) {
        this.enabled = enabled;
        this.allowedOrigins = allowedOrigins.toArray(String[]::new);
        this.themeColor = themeColor;
        this.updatedBy = actorId;
        this.updatedAt = at;
    }

    /** A new key: every snippet printed with the old one stops working at once. */
    public void rotateKey(UUID actorId, OffsetDateTime at) {
        this.widgetKey = newKey();
        this.updatedBy = actorId;
        this.updatedAt = at;
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public String widgetKey() {
        return widgetKey;
    }

    public boolean enabled() {
        return enabled;
    }

    public List<String> allowedOrigins() {
        return allowedOrigins == null ? List.of() : Arrays.asList(allowedOrigins.clone());
    }

    public String themeColor() {
        return themeColor;
    }

    public OffsetDateTime updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
