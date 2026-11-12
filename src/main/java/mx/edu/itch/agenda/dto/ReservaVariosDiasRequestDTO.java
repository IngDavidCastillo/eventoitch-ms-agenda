package mx.edu.itch.agenda.dto;

import java.time.LocalDate;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Cuerpo de POST /api/v1/reservas/varios-dias: el mismo espacio y horario en todos los dias
 * de fechaInicio a fechaFin (incluidos los dos). Ejemplo:
 * { "eventoId": 3, "espacioId": 9, "fechaInicio": "2026-11-10", "fechaFin": "2026-11-12",
 *   "horaInicio": "10:00", "horaFin": "12:00" }
 */
@Getter
@Setter
@NoArgsConstructor
public class ReservaVariosDiasRequestDTO {

    @NotNull(message = "es obligatorio")
    @Positive(message = "debe ser mayor que 0")
    private Long eventoId;

    @NotNull(message = "es obligatorio")
    @Positive(message = "debe ser mayor que 0")
    private Long espacioId;

    @NotNull(message = "es obligatoria")
    private LocalDate fechaInicio;

    @NotNull(message = "es obligatoria")
    private LocalDate fechaFin;

    @NotNull(message = "es obligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horaInicio;

    @NotNull(message = "es obligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horaFin;
}
