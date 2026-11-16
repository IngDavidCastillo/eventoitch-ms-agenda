package mx.edu.itch.agenda.dto;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * Lo que se manda a PATCH /api/v1/asistencias/evento/{eventoId}/dias de ms-asistencia (Andrea)
 * cuando se libera una reserva (contrato, seccion 9, "Aviso a ms-asistencia").
 *
 * vigentes: los dias que el evento TODAVIA tiene reservados (sin repetir y en orden), en formato AAAA-MM-DD.
 * Lista vacia si se cancelo todo. Con esto ms-asistencia recalcula totalDiasEvento de sus inscritos.
 * Ejemplo: { "vigentes": ["2026-11-10", "2026-11-12"] }
 *
 * Las fechas van como texto (y no como LocalDate) para que siempre salgan "2026-11-10": segun como se configure
 * Jackson, un LocalDate podria salir como arreglo [2026,11,10] y ms-asistencia no lo entenderia.
 */
public record AsistenciaDiasRequestDTO(List<String> vigentes) {

    /** Quita repetidos, ordena y convierte a texto AAAA-MM-DD (LocalDate.toString() ya usa ese formato). */
    public static AsistenciaDiasRequestDTO de(Collection<LocalDate> fechas) {
        return new AsistenciaDiasRequestDTO(fechas.stream().distinct().sorted().map(LocalDate::toString).toList());
    }
}
