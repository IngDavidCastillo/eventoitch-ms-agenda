package mx.edu.itch.agenda.config;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.edu.itch.agenda.client.AuthClient;
import mx.edu.itch.agenda.dto.ErrorResponseDTO;

/**
 * Reglas de seguridad de ms-agenda (contrato, secciones 5 y 9).
 * Sin sesiones: cada peticion trae su token JWT (ms-eventos reenvia el del organizador).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String ADMIN = "ADMINISTRADOR";
    private static final String ORGANIZADOR = "ORGANIZADOR";

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtService jwtService, AuthClient authClient,
            @Value("${auth.validar-sesion:true}") boolean validarSesion) throws Exception {

        http
            .cors(Customizer.withDefaults()) // usa el CorsConfigurationSource de CorsConfig
            .csrf(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e
                .authenticationEntryPoint(noAutenticado())
                .accessDeniedHandler(sinPermiso()))
            .authorizeHttpRequests(auth -> auth
                // Publico
                // Swagger (documentacion de la API): publico; se apaga con SWAGGER_HABILITADO=false
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                // Reservas de un evento: publico, porque ms-eventos lo pide para la lista de "Proximos eventos"
                // de la pagina de inicio (sin login). Sin token no se manda quien hizo la reserva.
                .requestMatchers(HttpMethod.GET, "/api/v1/reservas/evento/*").permitAll()
                // Reservar, reprogramar y liberar: ORGANIZADOR o ADMINISTRADOR (lo llama ms-eventos)
                .requestMatchers(HttpMethod.POST, "/api/v1/reservas", "/api/v1/reservas/varios-dias")
                    .hasAnyRole(ORGANIZADOR, ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/v1/reservas/*").hasAnyRole(ORGANIZADOR, ADMIN)
                .requestMatchers(HttpMethod.PATCH, "/api/v1/reservas/*/liberar", "/api/v1/reservas/evento/*/liberar")
                    .hasAnyRole(ORGANIZADOR, ADMIN)
                // Consultas (disponibilidad, por id, por evento, por espacio): cualquier autenticado
                .anyRequest().authenticated())
            .addFilterBefore(new JwtAuthFilter(jwtService, validarSesion ? authClient : null),
                    UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Este servicio no tiene usuarios con password (eso es de ms-autenticacion).
     * Declararlo evita que Spring genere el "Using generated security password".
     */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("ms-agenda no autentica con usuario y password");
        };
    }

    /** 401: falta el token, expiro o es invalido. */
    private AuthenticationEntryPoint noAutenticado() {
        return (request, response, ex) -> {
            Object motivo = request.getAttribute(JwtAuthFilter.ATRIBUTO_ERROR);
            String mensaje = motivo != null ? motivo.toString() : "Falta el token de autenticacion";
            escribirError(request, response, 401, "NO_AUTENTICADO", mensaje);
        };
    }

    /**
     * 403: el token es valido pero el rol no tiene acceso. Si es un ORGANIZADOR o ADMINISTRADOR que entro sin el
     * codigo del 2FA, se dice que falta (DOS_PASOS_REQUERIDO), para que el front lo lleve a Mi perfil.
     */
    private AccessDeniedHandler sinPermiso() {
        return (request, response, ex) -> {
            Authentication quien = SecurityContextHolder.getContext().getAuthentication();
            if (quien != null && quien.getPrincipal() instanceof UsuarioAutenticado u && u.faltaDosPasos()) {
                escribirError(request, response, 403, "DOS_PASOS_REQUERIDO", DosPasosObligatorio.MENSAJE);
                return;
            }
            escribirError(request, response, 403, "SIN_PERMISO", "Tu rol no tiene acceso a esta accion");
        };
    }

    private static void escribirError(HttpServletRequest request, HttpServletResponse response,
            int status, String error, String mensaje) throws IOException {
        ErrorResponseDTO cuerpo = new ErrorResponseDTO(status, error, mensaje, request.getRequestURI(), null);
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(cuerpo.toJson());
    }
}
