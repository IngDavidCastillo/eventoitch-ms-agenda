package mx.edu.itch.agenda.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Crear, mover y liberar piden ROLE_ORGANIZADOR o ROLE_ADMINISTRADOR: sin el codigo del 2FA el filtro da
 * ROLE_..._SIN_DOS_PASOS y SecurityConfig responde 403 DOS_PASOS_REQUERIDO (contrato, seccion 9).
 */
class JwtAuthFilterTest {

    final JwtService jwtService = mock(JwtService.class);

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private String autoridadCon(UsuarioAutenticado usuario) throws Exception {
        when(jwtService.validar("token-de-prueba")).thenReturn(usuario);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/reservas");
        req.addHeader("Authorization", "Bearer token-de-prueba");

        new JwtAuthFilter(jwtService, null).doFilter(req, new MockHttpServletResponse(), new MockFilterChain());

        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().iterator().next().toString();
    }

    @Test
    void unOrganizadorSinDosPasosNoRecibeSuRol() throws Exception {
        assertThat(autoridadCon(new UsuarioAutenticado(8L, "TOBA800101AAA", "ORGANIZADOR", true)))
                .isEqualTo("ROLE_ORGANIZADOR_SIN_DOS_PASOS");
    }

    @Test
    void unOrganizadorConDosPasosRecibeSuRol() throws Exception {
        assertThat(autoridadCon(new UsuarioAutenticado(8L, "TOBA800101AAA", "ORGANIZADOR")))
                .isEqualTo("ROLE_ORGANIZADOR");
    }
}
