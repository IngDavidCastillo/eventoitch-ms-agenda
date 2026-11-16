package mx.edu.itch.agenda.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import mx.edu.itch.agenda.entity.EstadoReserva;
import mx.edu.itch.agenda.entity.Reserva;

/**
 * Acceso a la tabla "reservas". Ya hereda de JpaRepository: save, findById, findAll, etc.
 */
@Repository
public interface ReservaRepository extends JpaRepository<Reserva, Long> {

    /**
     * Reservas RESERVADA del mismo espacio y fecha que se cruzan con el horario pedido (contrato, seccion 9).
     * Dos horarios chocan si: nuevaInicio < existenteFin  Y  nuevaFin > existenteInicio.
     * excluirId sirve al reprogramar: la reserva no debe chocar consigo misma (null al crear).
     */
    @Query("""
        SELECT r FROM Reserva r
        WHERE r.espacioId = :espacioId
          AND r.fecha = :fecha
          AND r.estado = mx.edu.itch.agenda.entity.EstadoReserva.RESERVADA
          AND r.horaInicio < :horaFin
          AND r.horaFin > :horaInicio
          AND (:excluirId IS NULL OR r.id <> :excluirId)
        ORDER BY r.horaInicio
    """)
    List<Reserva> buscarConflictos(Long espacioId, LocalDate fecha,
            LocalTime horaInicio, LocalTime horaFin, Long excluirId);

    /**
     * SELECT ... FOR UPDATE de todas las reservas de ese espacio y fecha.
     * Si dos peticiones quieren reservar el mismo espacio el mismo dia al mismo tiempo,
     * la segunda espera a que la primera termine su transaccion, y asi no se cuela una doble reserva.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Reserva r WHERE r.espacioId = :espacioId AND r.fecha = :fecha")
    List<Reserva> bloquearDia(Long espacioId, LocalDate fecha);

    // GET /reservas/evento/{eventoId}: todas, incluidas las LIBERADA (ms-eventos lee el estado)
    List<Reserva> findByEventoIdOrderByFechaAscHoraInicioAsc(Long eventoId);

    // Aviso a ms-asistencia: los dias que el evento todavia tiene reservados (RESERVADA)
    List<Reserva> findByEventoIdAndEstadoOrderByFechaAsc(Long eventoId, EstadoReserva estado);

    // GET /reservas/mias?desde=: las que hizo un usuario desde una fecha (RESERVADA y LIBERADA)
    List<Reserva> findByCreadaPorAndFechaGreaterThanEqualOrderByFechaAscHoraInicioAsc(Long creadaPor, LocalDate desde);

    // GET /reservas/espacio/{espacioId}?fecha=: ocupacion del dia (solo las RESERVADA)
    List<Reserva> findByEspacioIdAndFechaAndEstadoOrderByHoraInicioAsc(Long espacioId, LocalDate fecha,
            EstadoReserva estado);
}
