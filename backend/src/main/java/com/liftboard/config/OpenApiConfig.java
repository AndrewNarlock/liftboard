package com.liftboard.config;

import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.common.web.ClientInfo;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Describes the API for the generated OpenAPI document.
 *
 * <p>The document is the contract between the backend and the mobile app: a copy is committed at
 * {@code docs/api/openapi.json} and the mobile client's types are generated from it.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    /** The API version in the URL path. A breaking change needs a new version, not an edit. */
    public static final String API_VERSION = "v1";

    /** Name of the security scheme that endpoints needing an access token refer to. */
    public static final String BEARER = "bearer";

    static {
        // These controller parameters come from the access token and the connection, not from the
        // request, so they must not appear in the contract as parameters the app has to send.
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(AuthenticatedUser.class, ClientInfo.class);
    }

    /**
     * Returns the fixed top-level part of the OpenAPI document.
     *
     * @return the document header; the server URL is relative so the output does not depend on
     *     where the application happens to be running
     */
    @Bean
    public OpenAPI liftboardOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("LiftBoard API")
                        .version(API_VERSION)
                        .description("Log lifts at real gyms and compete on per-gym leaderboards. "
                                + "Errors use RFC 9457 problem details (see the ApiError schema)."))
                .servers(List.of(new Server().url("/").description("This server")))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("The access token from a Session. Lasts 15 minutes.")));
    }
}
