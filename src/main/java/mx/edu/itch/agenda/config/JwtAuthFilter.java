package mx.edu.itch.agenda.config;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.edu.itch.agenda.client.AuthClient;

/**
 * Lee el header "Authorization: Bearer ..." en cada peticion.
 * Si el token es valido (firma y expiracion) y ms-autenticacion dice que la sesion sigue activa,
 * deja registrado quien es el usuario y su rol (ROLE_...).
 * Si no es valido, no corta la peticion aqui: Spring Security responde 401 al final
 * si la ruta lo necesita, usando el motivo que guardamos en el request.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    /** Nombre del atributo donde se guarda por que fallo el token (lo lee SecurityConfig). */
    public static final String ATRIBUTO_ERROR = "errorAutenticacion";

    private final JwtService jwtService;

    /** null si AUTH_VALIDAR_SESION=false (solo revisa firma y expiracion, sin preguntar a ms-autenticacion). */
    private final AuthClient authClient;

    public JwtAuthFilter(JwtService jwtService, AuthClient authClient) {
        this.jwtService = jwtService;
        this.authClient = authClient;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");

        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            try {
                UsuarioAutenticado usuario = jwtService.validar(token);
                // Sesion cerrada (logout) o cerrada por inactividad: 401 con el motivo
                String motivo = authClient == null ? null : authClient.revisarSesion(header);
                if (motivo != null) {
                    request.setAttribute(ATRIBUTO_ERROR, motivo);
                } else {
                    // ORGANIZADOR o ADMINISTRADOR que entro sin el codigo del 2FA: no recibe su ROLE_ (crear, mover
                    // y liberar dan 403 DOS_PASOS_REQUERIDO), pero puede consultar la agenda
                    String autoridad = usuario.faltaDosPasos()
                            ? "ROLE_" + usuario.rol() + "_SIN_DOS_PASOS"
                            : "ROLE_" + usuario.rol();
                    var autoridades = List.of(new SimpleGrantedAuthority(autoridad));
                    var autenticacion = new UsernamePasswordAuthenticationToken(usuario, null, autoridades);
                    SecurityContextHolder.getContext().setAuthentication(autenticacion);
                }
            } catch (ExpiredJwtException e) {
                request.setAttribute(ATRIBUTO_ERROR, "El token expiro, inicia sesion de nuevo");
            } catch (JwtException | IllegalArgumentException e) {
                request.setAttribute(ATRIBUTO_ERROR, "El token es invalido");
            }
        }
        chain.doFilter(request, response);
    }
}
