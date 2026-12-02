package mx.edu.itch.agenda.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Un espacio apartado para un evento en una fecha y horario (tabla "reservas" en db_agenda).
 * Se llama Reserva (no Agenda) para no confundirse con el nombre del microservicio.
 * eventoId y espacioId son solo numeros: no hay llave foranea porque esos datos viven en otras bases.
 */
@Entity
@Table(name = "reservas", indexes = {
        @Index(name = "idx_reservas_espacio_fecha", columnList = "espacio_id, fecha"),
        @Index(name = "idx_reservas_creada_por", columnList = "creada_por, fecha"),
        @Index(name = "idx_reservas_fecha", columnList = "fecha, hora_inicio"),
        @Index(name = "idx_reservas_evento", columnList = "evento_id, fecha") })
@Getter
@Setter
@NoArgsConstructor
public class Reserva {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "evento_id", nullable = false)
    private Long eventoId;

    @Column(name = "espacio_id", nullable = false)
    private Long espacioId;

    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "hora_inicio", nullable = false)
    private LocalTime horaInicio;

    @Column(name = "hora_fin", nullable = false)
    private LocalTime horaFin;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private EstadoReserva estado = EstadoReserva.RESERVADA;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    /**
     * usuarioId (de ms-usuarios, tomado del token) de quien hizo la reserva. Sirve para "Mis reservas".
     * Puede ser null en las reservas que se hicieron antes de agregar esta columna.
     */
    @Column(name = "creada_por", updatable = false)
    private Long creadaPor;

    /** Se ejecuta solo antes del primer INSERT. */
    @PrePersist
    void alCrear() {
        fechaCreacion = LocalDateTime.now();
        if (estado == null) {
            estado = EstadoReserva.RESERVADA;
        }
    }
}
