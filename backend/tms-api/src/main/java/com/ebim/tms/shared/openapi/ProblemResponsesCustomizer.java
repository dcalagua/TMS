package com.ebim.tms.shared.openapi;

import com.ebim.tms.shared.api.ApiProblems;
import com.ebim.tms.shared.api.ProblemType;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.TreeMap;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * Publishes the error every operation may answer with: the RFC 9457 problem document ({@code application/problem+json})
 * that {@link ApiProblems} builds, whose {@code code} is one of {@link ProblemType}.
 *
 * <p>The contract declared no error at all, so the frontend wrote that document and the list of codes by hand - and the
 * list had fallen three codes behind the enum. Now the schema {@value #SCHEMA} carries every code, the shared response
 * {@value #RESPONSE} points to it, and it is the {@code default} response of every operation that declares none.
 *
 * <p>What one refusal adds beside the common members - the reason of a suspended tenant, the release gate's eligibility
 * and reasons - is not listed, and the schema does not close the object: JSON Schema admits members it does not name.
 * It does not say {@code additionalProperties: true} either, which would type every document as an open map in
 * TypeScript and drop its members from {@code Omit} and {@code keyof}. Validation failures' {@code errors} is
 * declared.
 */
@Component
public class ProblemResponsesCustomizer implements GlobalOpenApiCustomizer {

    static final String SCHEMA = "ApiProblem";
    static final String FIELD_ERROR_SCHEMA = "ApiProblemFieldError";
    static final String RESPONSE = "Problem";
    static final String MEDIA_TYPE = "application/problem+json";

    private static final String SCHEMA_REF = "#/components/schemas/";
    private static final String RESPONSE_REF = "#/components/responses/";
    private static final String STRING = "string";
    private static final String DEFAULT = "default";

    @Override
    public void customise(OpenAPI openApi) {
        Components components = openApi.getComponents() == null ? new Components() : openApi.getComponents();
        openApi.setComponents(components);
        components.addSchemas(FIELD_ERROR_SCHEMA, fieldError());
        components.addSchemas(SCHEMA, problem());
        components.setSchemas(new LinkedHashMap<>(new TreeMap<>(components.getSchemas())));
        components.addResponses(RESPONSE, new ApiResponse()
                .description("The request was refused: a problem document. Branch on its code, never on its detail.")
                .content(new Content().addMediaType(MEDIA_TYPE,
                        new MediaType().schema(reference(SCHEMA)))));
        if (openApi.getPaths() == null) {
            return;
        }
        openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
            ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
            if (!responses.containsKey(DEFAULT)) {
                responses.addApiResponse(DEFAULT, new ApiResponse().$ref(RESPONSE_REF + RESPONSE));
            }
            operation.setResponses(responses);
        }));
    }

    @SuppressWarnings("rawtypes")
    private static Schema problem() {
        Schema<String> code = typed(STRING);
        code.setEnum(new ArrayList<>(Arrays.stream(ProblemType.values()).map(ProblemType::code).toList()));
        code.setDescription("The stable machine code: what a client branches on.");
        Schema<?> errors = typed("array");
        errors.setItems(reference(FIELD_ERROR_SCHEMA));
        errors.setDescription("A validation failure's rejected fields.");

        Schema<?> problem = typed("object");
        problem.setDescription("An RFC 9457 problem document, as ApiProblems builds it for every error.");
        problem.addProperty("type", formatted(STRING, "uri"));
        problem.addProperty("title", typed(STRING));
        problem.addProperty("status", formatted("integer", "int32"));
        problem.addProperty("detail", typed(STRING));
        problem.addProperty("instance", formatted(STRING, "uri"));
        problem.addProperty("code", code);
        problem.addProperty("timestamp", formatted(STRING, "date-time"));
        problem.addProperty("correlationId", typed(STRING));
        problem.addProperty("errors", errors);
        problem.setRequired(new ArrayList<>(List.of("type", "title", "status", "code", "timestamp")));
        return problem;
    }

    @SuppressWarnings("rawtypes")
    private static Schema fieldError() {
        Schema<?> fieldError = typed("object");
        fieldError.addProperty("field", typed(STRING));
        fieldError.addProperty("message", typed(STRING));
        fieldError.setRequired(new ArrayList<>(List.of("field", "message")));
        return fieldError;
    }

    private static <T> Schema<T> typed(String type) {
        Schema<T> schema = new Schema<T>().specVersion(SpecVersion.V31);
        schema.setTypes(new LinkedHashSet<>(List.of(type)));
        schema.setType(type);
        return schema;
    }

    private static Schema<?> formatted(String type, String format) {
        Schema<?> schema = typed(type);
        schema.setFormat(format);
        return schema;
    }

    private static Schema<?> reference(String name) {
        Schema<?> schema = new Schema<>().specVersion(SpecVersion.V31);
        schema.set$ref(SCHEMA_REF + name);
        return schema;
    }
}
