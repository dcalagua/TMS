package com.ebim.tms.shared.openapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Carries {@link DeclaredNullability} into the contract: what is always present is {@code required}, what may
 * be null says so.
 *
 * <p>It resolves nothing on its own: it delegates to the chain - swagger's {@code ModelResolver} and
 * springdoc's converters - and only completes the schema the chain produced. A terminal converter here
 * would skip springdoc's (pages, {@code ResponseEntity}, files) without anything failing.
 *
 * <p>The decision per component, given the record's (or the component's) {@link JsonInclude}:
 * <table>
 *   <caption>presence and nullability by inclusion</caption>
 *   <tr><th>inclusion</th><th>non-null component</th><th>{@code @Nullable} component</th></tr>
 *   <tr><td>default ({@code ALWAYS})</td><td>required, {@code T}</td><td>required, {@code T | null}</td></tr>
 *   <tr><td>{@code NON_NULL}, {@code NON_ABSENT}</td><td>required, {@code T}</td><td>optional, {@code T}</td></tr>
 *   <tr><td>{@code NON_EMPTY}</td><td>required unless it can be empty</td><td>optional, {@code T}</td></tr>
 *   <tr><td>anything else</td><td>optional, {@code T}</td><td>optional, {@code T}</td></tr>
 * </table>
 *
 * <p>A record without the mark keeps what the chain read from Bean Validation as required, and every other
 * component that is not a primitive says it accepts {@code null} (unless its inclusion drops null keys): a request
 * body may send {@code "carrierId": null}, Jackson binds it as it binds an absent key, and a client typed
 * {@code carrierId?: string} could not write it. Jackson 3 refuses a null for a primitive, and an absent one with
 * it ({@code FAIL_ON_NULL_FOR_PRIMITIVES}), so a primitive is {@code required} and stays {@code T}.
 */
@Component
public class DeclaredNullabilityModelConverter implements ModelConverter {

    private static final String REF_PREFIX = "#/components/schemas/";
    private static final String NULL = "null";
    private static final String NULLABLE = "Nullable";

    @Override
    @SuppressWarnings("rawtypes")
    public Schema resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) {
            return null;
        }
        Schema resolved = chain.next().resolve(type, context, chain);
        if (resolved == null || type.getType() == null) {
            return resolved;
        }
        Class<?> raw = Json.mapper().constructType(type.getType()).getRawClass();
        if (!raw.isRecord()) {
            return resolved;
        }
        Schema target = resolved;
        if (resolved.get$ref() != null && resolved.get$ref().startsWith(REF_PREFIX)) {
            target = context.getDefinedModels().get(resolved.get$ref().substring(REF_PREFIX.length()));
        }
        if (target != null) {
            if (raw.isAnnotationPresent(DeclaredNullability.class)) {
                declare(raw, target);
            } else {
                admitNulls(raw, target);
            }
            repairReferencedModels(target, context);
        }
        return resolved;
    }

    /**
     * An unmarked record: a primitive is required, and what Bean Validation does not require, and is not a
     * primitive, accepts null.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void admitNulls(Class<?> record, Schema schema) {
        Map<String, Schema> properties = schema.getProperties();
        if (properties == null) {
            return;
        }
        List<String> required = schema.getRequired() == null ? List.of() : List.copyOf(schema.getRequired());
        JsonInclude.Include recordInclusion = inclusion(record).orElse(JsonInclude.Include.ALWAYS);
        for (RecordComponent component : record.getRecordComponents()) {
            String name = jsonName(component);
            JsonInclude.Include inclusion = componentInclusion(record, component).orElse(recordInclusion);
            if (!properties.containsKey(name) || required.contains(name)) {
                continue;
            }
            if (component.getType().isPrimitive()) {
                if (alwaysPresent(inclusion, false, component.getType())) {
                    schema.addRequiredItem(name);
                }
            } else if (keepsNulls(inclusion)) {
                properties.put(name, withNull(properties.get(name)));
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    static void declare(Class<?> record, Schema schema) {
        Map<String, Schema> properties = schema.getProperties();
        if (properties == null) {
            return;
        }
        JsonInclude.Include recordInclusion = inclusion(record).orElse(JsonInclude.Include.ALWAYS);
        for (RecordComponent component : record.getRecordComponents()) {
            String name = jsonName(component);
            if (!properties.containsKey(name)) {
                continue;
            }
            declare(schema, name, componentInclusion(record, component).orElse(recordInclusion),
                    isNullable(record, component), component.getType());
        }
        // Jackson also writes the record's own getX()/isX() (TripRouteMetrics.isComplete()): present like the rest.
        for (Method method : record.getDeclaredMethods()) {
            String name = derivedName(method);
            if (name != null && properties.containsKey(name)) {
                declare(schema, name, inclusion(method).orElse(recordInclusion),
                        hasNullable(method) || hasNullable(method.getAnnotatedReturnType()), method.getReturnType());
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void declare(Schema schema, String name, JsonInclude.Include inclusion, boolean nullable,
            Class<?> type) {
        Map<String, Schema> properties = schema.getProperties();
        Schema property = properties.get(name);
        properties.put(name, nullable && keepsNulls(inclusion) ? withNull(property) : withoutNull(property));
        if (alwaysPresent(inclusion, nullable, type)) {
            List<String> required = schema.getRequired();
            if (required == null || !required.contains(name)) {
                schema.addRequiredItem(name);
            }
        }
    }

    /** The property a public {@code getX()} or {@code isX()} is written as, or null when the method is not one. */
    private static String derivedName(Method method) {
        int prefix = method.getName().startsWith("get") ? 3 : method.getName().startsWith("is") ? 2 : 0;
        if (prefix == 0 || method.getName().length() == prefix || method.getParameterCount() > 0
                || !Modifier.isPublic(method.getModifiers()) || Modifier.isStatic(method.getModifiers())) {
            return null;
        }
        return Character.toLowerCase(method.getName().charAt(prefix)) + method.getName().substring(prefix + 1);
    }

    private static boolean keepsNulls(JsonInclude.Include inclusion) {
        return inclusion == JsonInclude.Include.ALWAYS || inclusion == JsonInclude.Include.USE_DEFAULTS;
    }

    private static boolean alwaysPresent(JsonInclude.Include inclusion, boolean nullable, Class<?> type) {
        return switch (inclusion) {
            case ALWAYS, USE_DEFAULTS -> true;
            case NON_NULL, NON_ABSENT -> !nullable;
            case NON_EMPTY -> !nullable && !canBeEmpty(type);
            default -> false;
        };
    }

    private static boolean canBeEmpty(Class<?> type) {
        return type.isArray() || Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type)
                || CharSequence.class.isAssignableFrom(type) || Optional.class.equals(type);
    }

    /**
     * Gives their type back to the <em>shared</em> schemas the chain marked {@code null}.
     *
     * <p>When a nullable component is another record resolved there for the first time, springdoc can put
     * {@code "null"} on the referenced <em>model</em> rather than on the property, and the model becomes
     * {@code "type": "null"}: the generated type is {@code null} and a screen sees {@code never} in a field
     * that does carry data. Whether a property may be null is not a property of the type it points to: the
     * same record may be required in another response. (Found by the WMS on its first slice.)
     */
    @SuppressWarnings("rawtypes")
    static void repairReferencedModels(Schema schema, ModelConverterContext context) {
        Map<String, Schema> properties = schema.getProperties();
        if (properties == null) {
            return;
        }
        for (Schema property : properties.values()) {
            Stream.concat(Stream.of(property), alternatives(property).stream())
                    .map(Schema::get$ref)
                    .filter(ref -> ref != null && ref.startsWith(REF_PREFIX))
                    .map(ref -> context.getDefinedModels().get(ref.substring(REF_PREFIX.length())))
                    .filter(Objects::nonNull)
                    .forEach(DeclaredNullabilityModelConverter::repairModel);
        }
    }

    /** Takes {@code "null"} out of a model's type and, if it is left without one, makes it an object. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void repairModel(Schema model) {
        Set<String> types = model.getTypes();
        boolean hadNull = (types != null && types.contains(NULL)) || NULL.equals(model.getType());
        if (!hadNull) {
            return;
        }
        Set<String> withoutNull = types == null ? new LinkedHashSet<>() : new LinkedHashSet<>(types);
        withoutNull.remove(NULL);
        if (withoutNull.isEmpty() && model.getProperties() != null) {
            withoutNull.add("object");
        }
        model.setNullable(null);
        model.setTypes(withoutNull.isEmpty() ? null : withoutNull);
        model.setType(withoutNull.size() == 1 ? withoutNull.iterator().next() : null);
    }

    /** The property, declared nullable: {@code [T, "null"]}, or {@code anyOf [$ref, null]} for a reference. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static Schema withNull(Schema property) {
        Schema stripped = withoutNull(property);
        if (stripped.get$ref() != null) {
            Schema reference = new Schema<>().specVersion(SpecVersion.V31);
            reference.set$ref(stripped.get$ref());
            Schema nullable = new Schema<>().specVersion(SpecVersion.V31);
            nullable.setAnyOf(new ArrayList<>(List.of(reference, nullType())));
            nullable.setDescription(stripped.getDescription());
            return nullable;
        }
        Set<String> types = stripped.getTypes() != null ? new LinkedHashSet<>(stripped.getTypes())
                : stripped.getType() != null ? new LinkedHashSet<>(List.of(stripped.getType())) : null;
        if (types == null) {
            // A schema with no type (a composition, "any") already admits null.
            return stripped;
        }
        types.add(NULL);
        stripped.setTypes(types);
        if (stripped.getEnum() != null && !stripped.getEnum().contains(null)) {
            List<Object> values = new ArrayList<>(stripped.getEnum());
            values.add(null);
            stripped.setEnum(values);
        }
        return stripped;
    }

    /** The property without {@code "null"}, in any of the forms the chain may have written it. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static Schema withoutNull(Schema property) {
        property.setNullable(null);
        Set<String> types = property.getTypes();
        if (types != null && types.contains(NULL) && types.size() > 1) {
            Set<String> withoutNull = new LinkedHashSet<>(types);
            withoutNull.remove(NULL);
            property.setTypes(withoutNull);
            if (withoutNull.size() == 1) {
                property.setType(withoutNull.iterator().next());
            }
        }
        if (property.getEnum() != null && property.getEnum().contains(null)) {
            List<Object> values = new ArrayList<>(property.getEnum());
            values.removeIf(value -> value == null);
            property.setEnum(values);
        }
        // A nullable reference arrives as anyOf/oneOf [{$ref}, {type: null}].
        for (List<Schema> alternatives : Arrays.asList(property.getAnyOf(), property.getOneOf())) {
            if (alternatives == null) {
                continue;
            }
            alternatives.removeIf(DeclaredNullabilityModelConverter::isOnlyNull);
            if (alternatives.size() == 1 && alternatives.get(0).get$ref() != null
                    && property.getProperties() == null && property.getTypes() == null) {
                Schema reference = new Schema<>().specVersion(SpecVersion.V31);
                reference.set$ref(alternatives.get(0).get$ref());
                reference.setDescription(property.getDescription());
                return reference;
            }
        }
        return property;
    }

    @SuppressWarnings("rawtypes")
    private static List<Schema> alternatives(Schema property) {
        List<Schema> all = new ArrayList<>();
        if (property.getAnyOf() != null) {
            all.addAll(property.getAnyOf());
        }
        if (property.getOneOf() != null) {
            all.addAll(property.getOneOf());
        }
        return all;
    }

    @SuppressWarnings("rawtypes")
    private static Schema nullType() {
        Schema schema = new Schema<>().specVersion(SpecVersion.V31);
        schema.setTypes(new LinkedHashSet<>(List.of(NULL)));
        schema.setType(NULL);
        return schema;
    }

    @SuppressWarnings("rawtypes")
    private static boolean isOnlyNull(Schema schema) {
        Set<String> types = schema.getTypes();
        return (types != null && types.size() == 1 && types.contains(NULL)) || NULL.equals(schema.getType());
    }

    /**
     * Whether the component carries an annotation named {@code Nullable}: JSpecify's is a type-use
     * annotation (on the component's type), the older ones are declarations (on the field or the accessor).
     */
    private static boolean isNullable(Class<?> record, RecordComponent component) {
        if (hasNullable(component.getAnnotatedType()) || hasNullable(component.getAccessor())) {
            return true;
        }
        Field field = field(record, component);
        return field != null && (hasNullable(field) || hasNullable(field.getAnnotatedType()));
    }

    private static boolean hasNullable(AnnotatedElement element) {
        for (Annotation annotation : element.getAnnotations()) {
            if (NULLABLE.equals(annotation.annotationType().getSimpleName())) {
                return true;
            }
        }
        return false;
    }

    private static Optional<JsonInclude.Include> inclusion(AnnotatedElement element) {
        JsonInclude include = element.getAnnotation(JsonInclude.class);
        return include == null ? Optional.empty() : Optional.of(include.value());
    }

    private static Optional<JsonInclude.Include> componentInclusion(Class<?> record, RecordComponent component) {
        Optional<JsonInclude.Include> onAccessor = inclusion(component.getAccessor());
        if (onAccessor.isPresent()) {
            return onAccessor;
        }
        Field field = field(record, component);
        return field == null ? Optional.empty() : inclusion(field);
    }

    private static Field field(Class<?> record, RecordComponent component) {
        try {
            return record.getDeclaredField(component.getName());
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    private static String jsonName(RecordComponent component) {
        JsonProperty property = component.getAccessor().getAnnotation(JsonProperty.class);
        if (property != null && !property.value().isEmpty()) {
            return property.value();
        }
        return component.getName();
    }
}
