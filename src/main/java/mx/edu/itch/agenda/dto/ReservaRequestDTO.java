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
 * Cuerpo de POST y PUT /api/v1/reservas. Ejemplo:
 * { "eventoId": 3, "espacioId": 9, "fecha": "2026-10-20", "horaInicio": "10:00", "horaFin": "12:00" }
 * Las reglas que comparan campos (horaFin mayor que horaInicio, fecha no pasada) van en ReservaService.
 */
@Getter
@Setter
@NoArgsConstructor
public class ReservaRequestDTO {

    @NotNull(message = "es obligatorio")
    @Positive(message = "debe ser mayor que 0")
    private Long eventoId;

    @NotNull(message = "es obligatorio")
    @Positive(message = "debe ser mayor que 0")
    private Long espacioId;

    @NotNull(message = "es obligatoria")
    private LocalDate fecha;

    @NotNull(message = "es obligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horaInicio;

    @NotNull(message = "es obligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horaFin;
}
