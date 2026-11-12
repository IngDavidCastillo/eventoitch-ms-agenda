package mx.edu.itch.agenda.exception;

import java.util.List;

/**
 * Traslape de horario, espacio en MANTENIMIENTO o reserva ya LIBERADA. GlobalExceptionHandler responde 409 CONFLICTO.
 * En "detalles" viajan las reservas con las que choca, para que quien llama sepa por que.
 */
public class ConflictoException extends RuntimeException {

    private final List<String> detalles;

    public ConflictoException(String message) {
        this(message, List.of());
    }

    public ConflictoException(String message, List<String> detalles) {
        super(message);
        this.detalles = detalles;
    }

    public List<String> getDetalles() {
        return detalles;
    }
}
