package com.bookstore.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.bson.types.ObjectId;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI description of the API, served at {@code /v3/api-docs}, with Swagger UI at {@code /swagger-ui.html}.
 * <p>
 * To call protected endpoints from Swagger UI: run {@code POST /api/auth/login}, copy {@code accessToken}
 * from the response, click <b>Authorize</b> and paste it (without the {@code Bearer } prefix).
 * <p>
 * Every endpoint requires the token by default; public ones opt out with an empty
 * {@code @SecurityRequirements}.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "Bookstore API", version = "v1",
                description = "Online bookstore: catalogue, cart, orders and user profile. "
                        + "Errors are RFC 7807 problem details."),
        security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH))
@SecurityScheme(name = OpenApiConfig.BEARER_AUTH, type = SecuritySchemeType.HTTP, scheme = "bearer",
        bearerFormat = "JWT", description = "The accessToken from /api/auth/login or /api/auth/register")
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";

    static {
        // ObjectIds travel as 24-character hex strings (see AppConfig), so document them as strings
        // instead of MongoDB's internal timestamp/counter structure.
        SpringDocUtils.getConfig()
                .replaceWithClass(ObjectId.class, String.class)
                // and keep an ObjectId filter field (e.g. BookSearchRequest.categoryIds) as one query parameter
                // instead of splitting it into its internal fields
                .addSimpleTypesForParameterObject(ObjectId.class);
    }
}
