package com.ebim.tms.shared.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * One schema name per class, not one per simple name.
 *
 * <h2>The defect it corrects</h2>
 *
 * <p>swagger names a schema after its class's simple name. This backend nests its records
 * ({@code CodViews.OrderView}, {@code LiveFleetView.Stop}, {@code OrderBatchResult.Item}), so 33 simple
 * names were shared by 88 classes and on every clash <em>one won in silence</em>: the published document
 * described the cash-on-delivery row where it meant the order ({@code OrderView}), and gave a partner the
 * office's cash-on-delivery request inside the integration API's order upsert. Nothing failed - Swagger
 * UI showed it, and a client generated from the document would have sent or read the wrong shape.
 *
 * <h2>How</h2>
 *
 * <p>{@code springdoc.use-fqn: true} makes the resolver name every schema by its qualified name, unique by
 * construction, and this customizer makes that readable again:
 * <ul>
 *   <li>the package goes: {@code com.ebim.tms.fleet.application.CarrierView} becomes {@code CarrierView},
 *       so the names that never clashed do not change;</li>
 *   <li>a nested class carries its enclosing class: {@code CodViews$OrderView} becomes
 *       {@code CodViewsOrderView};</li>
 *   <li>should two classes still yield one name, both are qualified with their module.</li>
 * </ul>
 * The result is deterministic - it does not depend on the order springdoc walks the controllers in - and
 * every {@code $ref} is rewritten. Pinned by {@code UniqueSchemaNamesCustomizerTest} and
 * {@code OpenApiContractIntegrationTest}; see {@code docs/frontend/API_TYPES.md}.
 */
@Component
public class UniqueSchemaNamesCustomizer implements GlobalOpenApiCustomizer {

    private static final String REF_PREFIX = "#/components/schemas/";

    /** A package prefix in front of a class name (which starts with an upper-case letter). */
    private static final Pattern PACKAGE = Pattern.compile("(?:[A-Za-z][a-z0-9_]*+\\.)++(?=[A-Z])");

    /** Package segments that say nothing about which module a class belongs to. */
    private static final Set<String> GENERIC_SEGMENTS =
            Set.of("api", "application", "domain", "infrastructure", "port", "web", "dto", "model", "shared");

    @Override
    @SuppressWarnings("rawtypes")
    public void customise(OpenAPI openApi) {
        Components components = openApi.getComponents();
        if (components == null || components.getSchemas() == null) {
            return;
        }
        Map<String, String> renames = renames(components.getSchemas().keySet());
        if (renames.isEmpty()) {
            return;
        }
        Map<String, Schema> renamed = new TreeMap<>();
        components.getSchemas().forEach((name, schema) -> renamed.put(renames.getOrDefault(name, name), schema));
        components.setSchemas(new LinkedHashMap<>(renamed));

        RefRewriter rewriter = new RefRewriter(renames);
        renamed.values().forEach(rewriter::schema);
        if (openApi.getPaths() != null) {
            openApi.getPaths().values().forEach(rewriter::path);
        }
        if (components.getResponses() != null) {
            components.getResponses().values().forEach(rewriter::response);
        }
        if (components.getRequestBodies() != null) {
            components.getRequestBodies().values().forEach(rewriter::body);
        }
        if (components.getParameters() != null) {
            components.getParameters().values().forEach(rewriter::parameter);
        }
        if (components.getHeaders() != null) {
            components.getHeaders().values().forEach(rewriter::header);
        }
    }

    /** Qualified name to readable, unique name - only the names that change. */
    static Map<String, String> renames(Set<String> qualifiedNames) {
        Map<String, List<String>> bySimpleName = new TreeMap<>();
        for (String qualified : qualifiedNames) {
            bySimpleName.computeIfAbsent(simple(qualified), key -> new ArrayList<>()).add(qualified);
        }
        Map<String, String> result = new TreeMap<>();
        for (Map.Entry<String, List<String>> group : bySimpleName.entrySet()) {
            List<String> members = group.getValue();
            Collections.sort(members);
            if (members.size() == 1) {
                putIfChanged(result, members.get(0), group.getKey());
                continue;
            }
            Map<String, String> qualifiedByModule = new TreeMap<>();
            for (String member : members) {
                qualifiedByModule.put(member, module(member) + group.getKey());
            }
            boolean distinct = qualifiedByModule.values().stream().distinct().count() == members.size();
            for (String member : members) {
                putIfChanged(result, member, distinct ? qualifiedByModule.get(member) : allCapitalized(member));
            }
        }
        return result;
    }

    /**
     * The name without packages. swagger builds the qualified name with {@code getCanonicalName()} - a
     * nested class is {@code ...application.CodViews.OrderView} - and a generic appends its capitalised
     * argument to the class: {@code ...api.PageResponseCom.ebim.tms.fleet.application.CarrierView}. A
     * lower-case segment is a package; an upper-case one followed by another upper-case one is the
     * enclosing class; an upper-case one followed by a package carries the capitalised root of the
     * argument's package ({@code Com}, {@code Java}), which is dropped.
     */
    static String simple(String qualified) {
        String[] segments = qualified.replace('$', '.').split("\\.");
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            String segment = segments[i];
            if (segment.isEmpty() || !Character.isUpperCase(segment.charAt(0))) {
                continue;
            }
            boolean last = i == segments.length - 1;
            if (last || Character.isUpperCase(segments[i + 1].charAt(0))) {
                name.append(segment);
                continue;
            }
            // A package follows: the end of this segment is the capitalised root of the generic
            // argument. If the segment is nothing but that root, it adds nothing.
            int lastUpperCase = 0;
            for (int j = segment.length() - 1; j > 0; j--) {
                if (Character.isUpperCase(segment.charAt(j))) {
                    lastUpperCase = j;
                    break;
                }
            }
            name.append(segment, 0, lastUpperCase);
        }
        return name.isEmpty() ? PACKAGE.matcher(qualified).replaceAll("") : name.toString();
    }

    /** The last package segment that says something: {@code tms.planning.application} gives {@code Planning}. */
    private static String module(String qualified) {
        int packageEnd = qualified.length();
        for (int i = 0; i < qualified.length(); i++) {
            if (Character.isUpperCase(qualified.charAt(i)) && (i == 0 || qualified.charAt(i - 1) == '.')) {
                packageEnd = i;
                break;
            }
        }
        String[] segments = qualified.substring(0, Math.max(0, packageEnd - 1)).split("\\.");
        for (int i = segments.length - 1; i >= 0; i--) {
            if (!segments[i].isEmpty() && !GENERIC_SEGMENTS.contains(segments[i])) {
                return capitalize(segments[i]);
            }
        }
        return "";
    }

    private static String allCapitalized(String qualified) {
        StringBuilder name = new StringBuilder();
        for (String segment : qualified.replace("$", ".").split("\\.")) {
            name.append(capitalize(segment));
        }
        return name.toString();
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static void putIfChanged(Map<String, String> map, String from, String to) {
        if (!from.equals(to)) {
            map.put(from, to);
        }
    }

    /** Walks the document and rewrites every renamed {@code $ref}. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static final class RefRewriter {

        private final Map<String, String> renames;
        private final Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());

        RefRewriter(Map<String, String> renames) {
            this.renames = renames;
        }

        void schema(Schema schema) {
            if (schema == null || !visited.add(schema)) {
                return;
            }
            String ref = schema.get$ref();
            if (ref != null && ref.startsWith(REF_PREFIX)) {
                String renamed = renames.get(ref.substring(REF_PREFIX.length()));
                if (renamed != null) {
                    schema.set$ref(REF_PREFIX + renamed);
                }
            }
            if (schema.getProperties() != null) {
                ((Map<String, Schema>) schema.getProperties()).values().forEach(this::schema);
            }
            schema(schema.getItems());
            if (schema.getAdditionalProperties() instanceof Schema additional) {
                schema(additional);
            }
            list(schema.getAllOf());
            list(schema.getAnyOf());
            list(schema.getOneOf());
            list(schema.getPrefixItems());
            schema(schema.getNot());
            if (schema.getDiscriminator() != null && schema.getDiscriminator().getMapping() != null) {
                Map<String, String> mapping = schema.getDiscriminator().getMapping();
                mapping.replaceAll((key, target) -> {
                    if (target != null && target.startsWith(REF_PREFIX)) {
                        String renamed = renames.get(target.substring(REF_PREFIX.length()));
                        return renamed == null ? target : REF_PREFIX + renamed;
                    }
                    return target;
                });
            }
        }

        void list(List<Schema> schemas) {
            if (schemas != null) {
                schemas.forEach(this::schema);
            }
        }

        void content(Content content) {
            if (content != null) {
                content.values().stream().map(MediaType::getSchema).forEach(this::schema);
            }
        }

        void path(PathItem path) {
            if (path.getParameters() != null) {
                path.getParameters().forEach(this::parameter);
            }
            for (Operation operation : path.readOperations()) {
                if (operation.getParameters() != null) {
                    operation.getParameters().forEach(this::parameter);
                }
                body(operation.getRequestBody());
                if (operation.getResponses() != null) {
                    operation.getResponses().values().forEach(this::response);
                }
            }
        }

        void parameter(Parameter parameter) {
            schema(parameter.getSchema());
            content(parameter.getContent());
        }

        void body(RequestBody body) {
            if (body != null) {
                content(body.getContent());
            }
        }

        void response(ApiResponse response) {
            content(response.getContent());
            if (response.getHeaders() != null) {
                response.getHeaders().values().forEach(this::header);
            }
        }

        void header(Header header) {
            schema(header.getSchema());
            content(header.getContent());
        }
    }
}
