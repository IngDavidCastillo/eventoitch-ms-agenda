package mx.edu.itch.agenda.exception;

/**
 * ms-espacios no respondio o respondio con un error inesperado. GlobalExceptionHandler responde 503 SERVICIO_NO_DISPONIBLE.
 */
public class ServicioNoDisponibleException extends RuntimeException {

    public ServicioNoDisponibleException(String message) {
        super(message);
    }

    public ServicioNoDisponibleException(String message, Throwable causa) {
        super(message, causa);
    }
}
