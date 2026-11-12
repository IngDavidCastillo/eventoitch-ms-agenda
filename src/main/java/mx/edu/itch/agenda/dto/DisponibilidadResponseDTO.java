package mx.edu.itch.agenda.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Respuesta de GET /api/v1/reservas/disponibilidad.
 * disponible = true si no hay ninguna reserva que se cruce; conflictos lista las que chocan.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DisponibilidadResponseDTO {

    private boolean disponible;
    private List<ReservaResponseDTO> conflictos;
}
