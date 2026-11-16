package mx.edu.itch.agenda.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Datos de la pagina de Swagger (/swagger-ui.html): titulo, descripcion y el boton "Authorize"
 * para pegar el token JWT (sin "Bearer ") y probar las rutas desde el navegador.
 */
@Configuration
public class OpenApiConfig {

    private static final String JWT = "jwt";

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("EventoITCH - ms-agenda")
                        .version("v1")
                        .description("Reservas de espacios por fecha y horario: traslape, margen de preparacion, varios dias y liberar. Contrato tecnico de EventoITCH (TecNM Campus Chilpancingo)."))
                .components(new Components()
                        .addSecuritySchemes(JWT, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Token de POST /api/v1/auth/login (ms-autenticacion), sin la palabra Bearer.")))
                .addSecurityItem(new SecurityRequirement().addList(JWT));
    }
}
