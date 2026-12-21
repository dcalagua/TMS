package com.ebim.tms.shared.openapi;

import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * Spreads a query argument that is a record into the loose parameters it binds from.
 *
 * <p>A list takes its filter and its page as records ({@code VehicleFilter}, {@code PageQuery}), and Spring binds
 * them from {@code ?code=&availabilityStatus=&page=&size=}. springdoc published each as one required query parameter
 * of object type, named after the argument ({@code filter}, {@code pageQuery}): 66 operations asked for something no
 * client can send, and a client generated from the contract could not name a single filter. springdoc's own switch,
 * {@code default-flat-param-object}, spreads them too - and also the {@code MultipartFile} of the 22 uploads, whose
 * file left the contract. So the rule is applied here, on the finished document, to query parameters only.
 *
 * <p>Each property of the record becomes a parameter, required when the record requires it, never typed
 * {@code null} (a query string has no null: an absent parameter is the null). The record's schema leaves the
 * components once nothing else refers to it.
 */
@Component
public class QueryObjectsCustomizer implements GlobalOpenApiCustomizer {

    private static final String REF_PREFIX = "#/components/schemas/";
    private static final String QUERY = "query";

    @Override
    @SuppressWarnings("rawtypes")
    public void customise(OpenAPI openApi) {
        Components components = openApi.getComponents();
        if (openApi.getPaths() == null || components == null || components.getSchemas() == null) {
            return;
        }
        Map<String, Schema> schemas = components.getSchemas();
        Set<String> spread = new TreeSet<>();
        openApi.getPaths().values().forEach(path -> path.readOperations()
                .forEach(operation -> spread(operation, schemas, spread)));
        if (spread.isEmpty()) {
            return;
        }
        String document = Json31.pretty(openApi);
        Map<String, Schema> kept = new LinkedHashMap<>(schemas);
        for (String name : spread) {
            if (!document.contains("\"" + REF_PREFIX + name + "\"")) {
                kept.remove(name);
            }
        }
        components.setSchemas(kept);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void spread(Operation operation, Map<String, Schema> schemas, Set<String> spread) {
        if (operation.getParameters() == null) {
            return;
        }
        List<Parameter> parameters = new ArrayList<>();
        for (Parameter parameter : operation.getParameters()) {
            String name = recordName(parameter);
            Schema record = name == null ? null : schemas.get(name);
            if (record == null || record.getProperties() == null) {
                parameters.add(parameter);
                continue;
            }
            spread.add(name);
            List<String> required = record.getRequired() == null ? List.of() : record.getRequired();
            ((Map<String, Schema>) record.getProperties()).forEach((property, schema) -> {
                boolean taken = operation.getParameters().stream().anyMatch(other -> property.equals(other.getName()))
                        || parameters.stream().anyMatch(other -> property.equals(other.getName()));
                if (!taken) {
                    Schema loose = DeclaredNullabilityModelConverter.withoutNull(schema);
                    parameters.add(new QueryParameter().name(property).required(required.contains(property))
                            .description(loose.getDescription()).schema(loose));
                }
            });
        }
        operation.setParameters(parameters);
    }

    /** The component a query parameter's schema refers to, or null when it is not a reference. */
    @SuppressWarnings("rawtypes")
    private static String recordName(Parameter parameter) {
        Schema schema = parameter.getSchema();
        if (!QUERY.equals(parameter.getIn()) || schema == null || schema.get$ref() == null
                || !schema.get$ref().startsWith(REF_PREFIX)) {
            return null;
        }
        return schema.get$ref().substring(REF_PREFIX.length());
    }
}
