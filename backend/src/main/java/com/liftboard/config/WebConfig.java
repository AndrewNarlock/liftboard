package com.liftboard.config;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.common.web.ClientInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Lets controllers declare {@link AuthenticatedUser} and {@link ClientInfo} parameters, so they get
 * the caller's identity and device facts without touching security or servlet classes.
 */
@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new AuthenticatedUserResolver());
        resolvers.add(new ClientInfoResolver());
    }

    /** Sends {@code /admin} and {@code /admin/} to the admin page's index file (docs/adr/0016). */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/admin", "/admin/index.html");
        registry.addRedirectViewController("/admin/", "/admin/index.html");
    }

    /** Resolves the caller from the verified access token in the security context. */
    static final class AuthenticatedUserResolver implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.getParameterType().equals(AuthenticatedUser.class);
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                NativeWebRequest request, WebDataBinderFactory binderFactory) {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
                try {
                    return new AuthenticatedUser(UUID.fromString(jwt.getSubject()));
                } catch (IllegalArgumentException | NullPointerException e) {
                    throw new ApiException(ErrorCode.UNAUTHENTICATED);
                }
            }
            throw new ApiException(ErrorCode.UNAUTHENTICATED);
        }
    }

    /** Resolves the client's address (after trusted proxies) and user agent. */
    static final class ClientInfoResolver implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.getParameterType().equals(ClientInfo.class);
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                NativeWebRequest request, WebDataBinderFactory binderFactory) {
            HttpServletRequest servlet = request.getNativeRequest(HttpServletRequest.class);
            if (servlet == null) {
                return new ClientInfo(null, null);
            }
            return new ClientInfo(servlet.getRemoteAddr(), servlet.getHeader(HttpHeaders.USER_AGENT));
        }
    }
}
