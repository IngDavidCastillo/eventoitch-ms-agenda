package mx.edu.itch.agenda.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Lo que se lee de GET /api/v1/espacios/{id} de ms-espacios (contrato de Roberta).
 * Solo se declaran los campos que usa Agenda; los demas se ignoran.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@Getter
@Setter
@NoArgsConstructor
public class EspacioRemotoDTO {

    private Long id;
    private String nombre;
    /** DISPONIBLE o MANTENIMIENTO. */
    private String estado;
    /** 1 activo, 0 dado de baja. */
    private Integer estatus;
}
