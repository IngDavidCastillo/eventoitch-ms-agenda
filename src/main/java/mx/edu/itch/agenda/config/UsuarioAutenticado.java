package mx.edu.itch.agenda.config;

/**
 * Quien hace la peticion, segun su token JWT.
 *
 * @param usuarioId     id del perfil en ms-usuarios
 * @param username      claim "sub" del token
 * @param rol           ESTUDIANTE, DOCENTE, ADMINISTRADOR, ORGANIZADOR o INVITADO
 * @param faltaDosPasos su rol tiene el 2FA obligatorio (DOS_PASOS_OBLIGATORIO) y el token no trae dosPasos=true
 */
public record UsuarioAutenticado(Long usuarioId, String username, String rol, boolean faltaDosPasos) {

    /** Sesion sin pendientes de verificacion en dos pasos. */
    public UsuarioAutenticado(Long usuarioId, String username, String rol) {
        this(usuarioId, username, rol, false);
    }
}
