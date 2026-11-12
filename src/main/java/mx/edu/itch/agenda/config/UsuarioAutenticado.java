package mx.edu.itch.agenda.config;

/**
 * Quien hace la peticion, segun su token JWT.
 *
 * @param usuarioId id del perfil en ms-usuarios
 * @param username  claim "sub" del token
 * @param rol       ESTUDIANTE, DOCENTE, ADMINISTRADOR, ORGANIZADOR o INVITADO
 */
public record UsuarioAutenticado(Long usuarioId, String username, String rol) {
}
