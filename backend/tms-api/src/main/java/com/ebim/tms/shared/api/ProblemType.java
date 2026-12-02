package com.ebim.tms.shared.api;

import java.net.URI;
import org.springframework.http.HttpStatus;

/**
 * The stable catalogue of machine-readable error identifiers returned by the API.
 *
 * <p>Every error response is an RFC 9457 {@code application/problem+json} document whose
 * {@code type} is one of these URNs and whose {@code code} extension is the same slug in
 * short form. Clients branch on {@code type}/{@code code}, never on {@code detail}, which is
 * human-readable prose and may change.
 *
 * <p>A URN is used rather than an {@code https://} URL because the identifier must be stable
 * and unambiguous, and RFC 9457 does not require the type URI to be dereferenceable.
 */
public enum ProblemType {

    /** No credentials, or credentials that could not be verified. */
    UNAUTHENTICATED("unauthenticated", "Authentication required", HttpStatus.UNAUTHORIZED),

    /** A bearer token was presented but is expired, malformed, or fails signature/issuer/audience checks. */
    INVALID_TOKEN("invalid-token", "Invalid access token", HttpStatus.UNAUTHORIZED),

    /**
     * The token is valid, but the identity behind it has no active TMS profile. Distinct from
     * {@link #UNAUTHENTICATED} on purpose: re-authenticating will not help, an administrator must act.
     */
    PRINCIPAL_NOT_PROVISIONED("principal-not-provisioned", "User is not provisioned in TMS", HttpStatus.FORBIDDEN),

    /** The endpoint is company-scoped and the request carried no {@code X-Company-Id} header. */
    COMPANY_SCOPE_REQUIRED("company-scope-required", "Company scope is required", HttpStatus.BAD_REQUEST),

    /** The {@code X-Company-Id} header is present but is not a UUID. */
    COMPANY_SCOPE_INVALID("company-scope-invalid", "Company scope is malformed", HttpStatus.BAD_REQUEST),

    /** The requested company exists as far as the client knows, but the caller holds no active membership in it. */
    COMPANY_SCOPE_FORBIDDEN("company-scope-forbidden", "Company scope is not allowed", HttpStatus.FORBIDDEN),

    /**
     * The organization's commercial contract does not allow it to operate right now (EBIM MasterAdmin
     * snapshot, {@code appActive=false}). Not a permission problem: no role can lift it, and no data is
     * lost - operation resumes when the contract does.
     */
    COMMERCIAL_ACCESS_SUSPENDED("commercial-access-suspended", "Commercial access is suspended", HttpStatus.FORBIDDEN),

    /**
     * EBIM MasterAdmin has suspended the operation of the organization ({@code lifecycle.v1}, ADR-021):
     * writes are refused, reads go on. Distinct from {@link #COMMERCIAL_ACCESS_SUSPENDED} (commercial is
     * not operational access, D-14) and from {@link #ACCESS_DENIED}: no role can lift it, and no data is
     * lost - operation resumes when MasterAdmin sends {@code ACTIVE}. The document also carries the
     * contract's stable {@code error: TENANT_SUSPENDED} and the {@code reason}.
     */
    TENANT_SUSPENDED("tenant-suspended", "Tenant operation is suspended", HttpStatus.LOCKED),

    /** Authenticated and scoped, but the caller lacks the permission the operation requires. */
    ACCESS_DENIED("access-denied", "Access denied", HttpStatus.FORBIDDEN),

    /** Bean Validation rejected the request body, path variables or query parameters. */
    VALIDATION_FAILED("validation-failed", "Request validation failed", HttpStatus.BAD_REQUEST),

    /** The request could not be read at all: unparseable JSON, wrong parameter type, missing parameter. */
    MALFORMED_REQUEST("malformed-request", "Malformed request", HttpStatus.BAD_REQUEST),

    /** The addressed resource does not exist inside the caller's company scope. */
    RESOURCE_NOT_FOUND("resource-not-found", "Resource not found", HttpStatus.NOT_FOUND),

    /** A business invariant or an optimistic-locking check refused the change. */
    CONFLICT("conflict", "Conflicting request", HttpStatus.CONFLICT),

    /**
     * An {@code Idempotency-Key} was reused with a different payload. Distinct from
     * {@link #CONFLICT} because the caller's reaction is different in kind: a conflict means
     * "reload and try again", this means "your own client sent two different bodies under one
     * key", and telling a partner integration those apart is the difference between a retry loop
     * and a bug report.
     */
    IDEMPOTENCY_KEY_REUSED("idempotency-key-reused", "Idempotency key reused", HttpStatus.CONFLICT),

    /**
     * A person tried to dispatch a trip in a company whose dispatch mode is
     * {@code EXTERNAL_REQUIRED} (ADR-013 section 4) without an override. Distinct from
     * {@link #CONFLICT} because the reaction is specific: wait for the warehouse's dispatch, or ask
     * someone holding {@code planning.trip:dispatch-override} to dispatch with a reason.
     */
    DISPATCH_REQUIRES_EXTERNAL_CONFIRMATION("dispatch-requires-external-confirmation",
            "Dispatch requires the warehouse's confirmation", HttpStatus.CONFLICT),

    /**
     * The driver tried to start a trip and the company does not let drivers start trips
     * ({@code company_settings.driver_can_start_trip}, ADR-044). The office dispatches it.
     */
    DRIVER_START_DISABLED("driver-start-disabled", "Drivers may not start trips in this company",
            HttpStatus.CONFLICT),

    /**
     * The driver tried to reorder their stops and the company does not let drivers do it
     * ({@code company_settings.driver_stop_reorder = DISABLED}, ADR-045). The office's order stands.
     */
    STOP_REORDER_DISABLED("stop-reorder-disabled", "Drivers may not reorder their stops in this company",
            HttpStatus.CONFLICT),

    /**
     * The driver tried to reorder the stops of a trip that is not on the road (ADR-045). Before dispatch
     * the plan, and the warehouse's loading order, belong to the office (ADR-013 section 9); after it is
     * finished there is nothing left to reorder.
     */
    STOP_REORDER_NOT_ON_ROAD("stop-reorder-not-on-road", "Stops are reordered only while the trip is on the road",
            HttpStatus.CONFLICT),

    /**
     * A new stop order was computed on a trip that has changed since: its version moved, or the set of
     * pending stops is no longer the one sent - a stop was reached or closed meanwhile (ADR-037, ADR-045).
     * Reload the route and decide again.
     */
    STOP_SEQUENCE_CHANGED("stop-sequence-changed", "The trip's stops changed since this order was computed",
            HttpStatus.CONFLICT),

    /** The office tried to approve or reject a driver's stop order proposal that is no longer pending (ADR-045). */
    STOP_REORDER_PROPOSAL_CLOSED("stop-reorder-proposal-closed", "This stop order proposal is no longer pending",
            HttpStatus.CONFLICT),

    /**
     * A cash-on-delivery action the company has not switched on (ADR-046): a collection on a failed
     * delivery without {@code cod_collect_on_failed_delivery}, or a collection task without
     * {@code cod_collect_without_delivery}. The app says so instead of retrying.
     */
    COD_FEATURE_DISABLED("cod-feature-disabled", "This cash-on-delivery option is off in this company",
            HttpStatus.CONFLICT),

    /**
     * A carrier's document names an issuer tax id other than the carrier's own (V66, ADR-024 part 2
     * item 3, ADR-027). Distinct from {@link #VALIDATION_FAILED} because the payload is well formed:
     * either the document belongs to another carrier or the carrier's master data is wrong, and a
     * person has to say which.
     */
    ISSUER_TAX_ID_MISMATCH("issuer-tax-id-mismatch", "Issuer tax id does not match the carrier",
            HttpStatus.UNPROCESSABLE_ENTITY),

    /**
     * A reported payment is larger than what is still owed on the invoice (V67, ADR-023 section 2):
     * total, minus credit notes, plus debit notes, minus the withholdings, minus what was
     * already paid. Well formed, and refused on its merits: either the payment is against the wrong
     * invoice or a note TMS has not seen exists, and a person has to say which.
     */
    PAYMENT_EXCEEDS_BALANCE("payment-exceeds-balance", "Payment exceeds the open balance",
            HttpStatus.UNPROCESSABLE_ENTITY),

    /** A payment in another currency than its invoice's (V67). TMS invents no exchange rate. */
    PAYMENT_CURRENCY_MISMATCH("payment-currency-mismatch", "Payment currency differs from the invoice's",
            HttpStatus.UNPROCESSABLE_ENTITY),

    /**
     * A capability this deployment has not been configured for was asked of it - today, only
     * proof-of-delivery evidence storage ({@code tms.storage.evidence.mode}).
     *
     * <p>Distinct from {@link #INTERNAL_ERROR} because nothing is broken, and from
     * {@link #CONFLICT} because no request the caller could make would succeed: a client's correct
     * reaction is to stop offering the feature, not to retry or to change its payload. Distinct
     * from a 404 too - the endpoint exists, and pretending otherwise would send an integrator
     * looking for a typo in their URL.
     */
    STORAGE_UNAVAILABLE("storage-unavailable", "Storage is not configured", HttpStatus.SERVICE_UNAVAILABLE),

    /**
     * The generalisation of {@link #STORAGE_UNAVAILABLE}, for the second capability that a
     * deployment must switch on before it can be used: outbound webhooks, which need a key to
     * encrypt subscription secrets with ({@code tms.integration.webhooks.secret-key}).
     *
     * <p>Kept as a distinct code rather than folded into {@link #STORAGE_UNAVAILABLE} - which
     * names storage in its own slug and would now be lying - and separate from
     * {@link #INTERNAL_ERROR} for the same reason that one is: nothing is broken, and no request
     * the caller could make would succeed. The correct client reaction is to stop offering the
     * feature until an administrator configures it.
     */
    FEATURE_NOT_CONFIGURED("feature-not-configured", "Feature is not configured", HttpStatus.SERVICE_UNAVAILABLE),

    /**
     * A request body over an endpoint's documented limit - today the 2 MB of a warehouse dispatch
     * document (WAREHOUSE_EXECUTION_V1 §4.1). Distinct because the only fix is a smaller body.
     */
    PAYLOAD_TOO_LARGE("payload-too-large", "Payload too large", HttpStatus.PAYLOAD_TOO_LARGE),

    /**
     * An anonymous caller asked too often (ADR-029: the public tracking link). Carries a
     * {@code Retry-After} header; never raised for an authenticated request.
     */
    RATE_LIMITED("rate-limited", "Too many requests", HttpStatus.TOO_MANY_REQUESTS),

    /**
     * A calculation needs coordinates that master data does not have yet - today, optimising a
     * route's stops (ADR-030) when its origin or a stop was never geocoded. Distinct from
     * {@link #MALFORMED_REQUEST}: the request is fine, and the fix is in Ubicaciones, not in it.
     */
    MISSING_COORDINATES("missing-coordinates", "Locations without coordinates", HttpStatus.BAD_REQUEST),

    /**
     * The AI provider failed, timed out, refused, or answered with something unusable (ADR-030).
     * 502 and not 500: TMS is fine and the request was valid; an upstream service let it down,
     * and the same request may well succeed in a minute. Not raised when the assistant is simply
     * not configured - that is {@link #FEATURE_NOT_CONFIGURED}.
     */
    AI_UNAVAILABLE("ai-unavailable", "AI assistant unavailable", HttpStatus.BAD_GATEWAY),

    /** Anything unexpected. The detail is deliberately generic; the cause is only in the server log. */
    INTERNAL_ERROR("internal-error", "Internal server error", HttpStatus.INTERNAL_SERVER_ERROR);

    private static final String URN_PREFIX = "urn:tms:problem:";

    /**
     * Best-effort classification for a failure Spring MVC already turned into a status code
     * (unsupported media type, method not allowed, unreadable body, ...). Specific handlers
     * pick their type explicitly; this only keeps the generic ones from being untyped.
     */
    public static ProblemType forStatus(org.springframework.http.HttpStatusCode status) {
        if (status.is5xxServerError()) {
            return INTERNAL_ERROR;
        }
        if (status.value() == HttpStatus.NOT_FOUND.value()) {
            return RESOURCE_NOT_FOUND;
        }
        if (status.value() == HttpStatus.CONFLICT.value()) {
            return CONFLICT;
        }
        if (status.value() == HttpStatus.UNAUTHORIZED.value()) {
            return UNAUTHENTICATED;
        }
        if (status.value() == HttpStatus.FORBIDDEN.value()) {
            return ACCESS_DENIED;
        }
        return MALFORMED_REQUEST;
    }

    private final String code;
    private final String title;
    private final HttpStatus status;

    ProblemType(String code, String title, HttpStatus status) {
        this.code = code;
        this.title = title;
        this.status = status;
    }

    /** Short machine code, also emitted as the {@code code} extension member. */
    public String code() {
        return code;
    }

    public URI type() {
        return URI.create(URN_PREFIX + code);
    }

    public String title() {
        return title;
    }

    public HttpStatus status() {
        return status;
    }
}
