package mx.edu.itch.agenda.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mx.edu.itch.agenda.entity.EstadoReserva;

/**
 * Lo que devuelve la API de una reserva. ms-eventos lee "id" y "estado" (RESERVADA o LIBERADA).
 */
@JsonPropertyOrder({ "id", "eventoId", "espacioId", "fecha", "horaInicio", "horaFin", "estado", "fechaCreacion", "creadaPor", "asistenciaActualizada" })
@Getter
@Setter
@NoArgsConstructor
public class ReservaResponseDTO {

    private Long id;
    private Long eventoId;
    private Long espacioId;
    private LocalDate fecha;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime horaInicio;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime horaFin;

    private EstadoReserva estado;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime fechaCreacion;

    /** usuarioId de quien la hizo (null en reservas viejas). */
    private Long creadaPor;

    /**
     * Solo en las respuestas de liberar (contrato, seccion 9, "Aviso a ms-asistencia"):
     * true si ms-asistencia recibio los dias vigentes, false si no respondio.
     * En las demas respuestas es null y no aparece en el JSON.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean asistenciaActualizada;
}
