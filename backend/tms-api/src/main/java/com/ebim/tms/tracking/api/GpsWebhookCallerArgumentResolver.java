package com.ebim.tms.tracking.api;

import com.ebim.tms.tracking.application.GpsWebhookService;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Hands a GPS webhook handler the authenticated connection (V85), the way
 * {@code IntegrationPrincipalArgumentResolver} hands an integration handler its principal. Resolved
 * from the security context only - never from the request - so a handler cannot be reached with a
 * caller the signature filter did not produce.
 */
@Configuration
public class GpsWebhookCallerArgumentResolver implements HandlerMethodArgumentResolver, WebMvcConfigurer {

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(this);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return GpsWebhookService.Caller.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
            NativeWebRequest request, WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof GpsWebhookService.Caller caller) {
            return caller;
        }
        throw new IllegalStateException("a GPS webhook endpoint was reached without a verified signature");
    }
}
