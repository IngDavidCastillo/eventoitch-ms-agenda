package mx.edu.itch.agenda.exception;

/**
 * Una regla de negocio no se cumple (por ejemplo, horaFin antes de horaInicio). GlobalExceptionHandler responde 400 VALIDACION.
 */
public class ValidacionException extends RuntimeException {

    public ValidacionException(String message) {
        super(message);
    }
}
