package com.ebim.tms.shared.openapi;

import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.UUIDSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Keeps out of the contract the controller arguments the server supplies itself.
 *
 * <p>{@link CompanyScope}, the integration credential's principal and the GPS webhook's caller reach a
 * controller through one of TMS's {@link HandlerMethodArgumentResolver}s, from the token and the filter
 * chain - never from the request. springdoc does not know that. It published each of them as a required
 * query parameter - some 480 operations asked a client to send {@code ?scope=} with the whole membership in
 * it, which no client does and no server reads - and on the 25 multipart uploads it took the
 * {@code CompanyScope} for the request body and left the file out of the contract altogether.
 *
 * <p>The rule is generic, so that a module adding a resolver does not have to remember this class: a type
 * that one of TMS's own resolvers supplies to some controller is ignored by springdoc as a request argument.
 * Spring's and Spring Data's resolvers are left alone - springdoc knows what those mean. What the caller
 * really sends for a {@code CompanyScope} is the {@value ApiHeaders#COMPANY_ID} header, so that header is
 * declared where the operation did not already declare it.
 */
@Component
public class ServerResolvedArgumentsCustomizer implements GlobalOperationCustomizer, SmartInitializingSingleton {

    private static final String COMPANY_HEADER_DESCRIPTION = "Id of a company the caller is a member of";
    private static final String TMS_PACKAGE = "com.ebim.tms.";

    private final ObjectProvider<RequestMappingHandlerAdapter> handlerAdapters;
    private final ObjectProvider<RequestMappingHandlerMapping> handlerMappings;

    public ServerResolvedArgumentsCustomizer(ObjectProvider<RequestMappingHandlerAdapter> handlerAdapters,
            ObjectProvider<RequestMappingHandlerMapping> handlerMappings) {
        this.handlerAdapters = handlerAdapters;
        this.handlerMappings = handlerMappings;
    }

    /** Before the first document is built - springdoc builds it on the first request for it. */
    @Override
    public void afterSingletonsInstantiated() {
        Class<?>[] resolved = serverResolvedTypes().toArray(Class<?>[]::new);
        if (resolved.length > 0) {
            SpringDocUtils.getConfig().addRequestWrapperToIgnore(resolved);
        }
    }

    /** The argument types TMS's own resolvers supply to at least one controller method. */
    Set<Class<?>> serverResolvedTypes() {
        List<HandlerMethodArgumentResolver> resolvers = handlerAdapters.orderedStream()
                .flatMap(adapter -> customResolvers(adapter).stream())
                .filter(resolver -> resolver.getClass().getName().startsWith(TMS_PACKAGE))
                .toList();
        Set<Class<?>> types = new TreeSet<>((left, right) -> left.getName().compareTo(right.getName()));
        if (resolvers.isEmpty()) {
            return types;
        }
        Predicate<MethodParameter> serverResolved = argument ->
                resolvers.stream().anyMatch(resolver -> resolver.supportsParameter(argument));
        handlerMappings.orderedStream().forEach(mapping -> mapping.getHandlerMethods().values().forEach(method ->
                Arrays.stream(method.getMethodParameters()).filter(serverResolved)
                        .forEach(argument -> types.add(argument.getParameterType()))));
        return types;
    }

    private static List<HandlerMethodArgumentResolver> customResolvers(RequestMappingHandlerAdapter adapter) {
        List<HandlerMethodArgumentResolver> resolvers = adapter.getCustomArgumentResolvers();
        return resolvers == null ? List.of() : resolvers;
    }

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        boolean companyScoped = Arrays.stream(handlerMethod.getMethodParameters())
                .anyMatch(argument -> CompanyScope.class.equals(argument.getParameterType()));
        if (companyScoped && !declaresCompanyHeader(operation)) {
            operation.addParametersItem(new HeaderParameter()
                    .name(ApiHeaders.COMPANY_ID)
                    .required(true)
                    .description(COMPANY_HEADER_DESCRIPTION)
                    .schema(new UUIDSchema()));
        }
        return operation;
    }

    private static boolean declaresCompanyHeader(Operation operation) {
        List<Parameter> parameters = operation.getParameters();
        return parameters != null && parameters.stream().anyMatch(parameter ->
                "header".equals(parameter.getIn()) && ApiHeaders.COMPANY_ID.equalsIgnoreCase(parameter.getName()));
    }
}
