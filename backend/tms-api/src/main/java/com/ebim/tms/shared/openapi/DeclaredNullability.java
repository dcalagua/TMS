package com.ebim.tms.shared.openapi;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * This <em>response</em> record declares which of its components may be null: every component is non-null
 * unless it carries {@code @Nullable} ({@code org.jspecify.annotations.Nullable}, Spring's own since
 * Framework 7; any annotation named {@code Nullable} is honoured, so an IDE's other import does not turn a
 * nullable field into a required one).
 *
 * <h2>Why it is needed</h2>
 *
 * <p>springdoc cannot tell which component of a record may be null, so without this mark it publishes
 * <em>every</em> property as optional and none as nullable: the TypeScript generated from that contract
 * says {@code zone.id} may be missing and {@code zone.description} is never null - wrong both ways, and
 * the reason the frontend wrote its types by hand.
 *
 * <p>With the mark, {@link DeclaredNullabilityModelConverter} publishes what the JSON actually carries.
 * TMS serialises nulls (Jackson's default inclusion), so every key is present:
 * <ul>
 *   <li>a component without {@code @Nullable} is {@code required} and not nullable - {@code field: T};</li>
 *   <li>a {@code @Nullable} component is {@code required} and nullable - {@code field: T | null}.</li>
 * </ul>
 * A record or component under {@code @JsonInclude(NON_NULL)} (or stricter) drops its null keys, so there a
 * {@code @Nullable} component is optional and not nullable - {@code field?: T}.
 *
 * <p>A figure the record derives in a {@code getX()} or {@code isX()} of its own is serialised too, and follows the
 * same rule: the {@code @Nullable}, if any, goes on the method.
 *
 * <h2>Why it is opt-in</h2>
 *
 * <p>Declaring a field non-null that is sometimes null produces a type that lies in the dangerous direction:
 * TypeScript takes for granted an access that returns {@code null} at run time. So the default stays
 * "everything optional", and a record is marked <em>when somebody has checked its nulls</em> against the
 * entity, the column and the mapper that builds it. See {@code docs/frontend/API_TYPES.md}.
 *
 * <p>Responses only. A record without the mark - a request body, above all - is published by Bean Validation:
 * what {@code @NotNull}, {@code @NotBlank} or {@code @NotEmpty} demands is required, and the rest is optional and
 * accepts {@code null}, since Jackson binds an absent component and a null one alike. A primitive is the exception:
 * Jackson 3 refuses it absent as it refuses it null, so it is required. See
 * {@link DeclaredNullabilityModelConverter}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface DeclaredNullability {
}
