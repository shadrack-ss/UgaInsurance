package ug.ugainsurance.shared.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.media.StringSchema;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The API description at /v3/api-docs and Swagger UI at /swagger-ui.html. */
@Configuration
class OpenApiConfig {

    @Bean
    OpenAPI ugaInsuranceApi() {
        return new OpenAPI().info(new Info()
                .title("UgaInsurance API")
                .version("v1")
                .description("Learn, apply, pay and claim. Errors share one shape: code, message, field (SDD 3.4.3)."));
    }

    /** Every /v1 operation accepts the insurer's code; without it the dev default is used. */
    @Bean
    GlobalOperationCustomizer insurerHeader() {
        return (operation, handlerMethod) -> operation.addParametersItem(new HeaderParameter()
                .name("X-Insurer")
                .description("The insurer's code, e.g. demo")
                .required(false)
                .schema(new StringSchema()));
    }
}
