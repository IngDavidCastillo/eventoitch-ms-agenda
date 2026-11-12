package mx.edu.itch.agenda.exception;

/**
 * El recurso pedido no existe (reserva o espacio). GlobalExceptionHandler responde 404 NO_ENCONTRADO.
 */
public class RecursoNoEncontradoException extends RuntimeException {

    public RecursoNoEncontradoException(String message) {
        super(message);
    }
}
