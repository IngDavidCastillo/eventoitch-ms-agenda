package mx.edu.itch.agenda.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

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
     * Va como SQL directo con FOR UPDATE simple: con @Lock, Hibernate escribe "FOR UPDATE OF r1_0",
     * y TiDB (la base de la nube) lee r1_0 como tabla y truena con "Table 'db_agenda.r1_0' doesn't exist".
     */
    @Query(value = "SELECT * FROM reservas WHERE espacio_id = :espacioId AND fecha = :fecha FOR UPDATE",
            nativeQuery = true)
    List<Reserva> bloquearDia(Long espacioId, LocalDate fecha);

    // GET /reservas/evento/{eventoId}: todas, incluidas las LIBERADA (ms-eventos lee el estado)
    List<Reserva> findByEventoIdOrderByFechaAscHoraInicioAsc(Long eventoId);

    // Aviso a ms-asistencia: los dias que el evento todavia tiene reservados (RESERVADA)
    List<Reserva> findByEventoIdAndEstadoOrderByFechaAsc(Long eventoId, EstadoReserva estado);

    // GET /reservas/mias?desde=: las que hizo un usuario desde una fecha (RESERVADA y LIBERADA)
    List<Reserva> findByCreadaPorAndFechaGreaterThanEqualOrderByFechaAscHoraInicioAsc(Long creadaPor, LocalDate desde);

    /**
     * GET /reservas?desde=&hasta=: todas las reservas de un rango de fechas en UNA consulta
     * (antes el front pedia espacio por espacio y dia por dia). espacioId es opcional (null = todos)
     * y conLiberadas decide si tambien salen las LIBERADA.
     */
    @Query("""
        SELECT r FROM Reserva r
        WHERE r.fecha BETWEEN :desde AND :hasta
          AND (:espacioId IS NULL OR r.espacioId = :espacioId)
          AND (:conLiberadas = TRUE OR r.estado = mx.edu.itch.agenda.entity.EstadoReserva.RESERVADA)
        ORDER BY r.fecha, r.horaInicio
    """)
    List<Reserva> buscarRango(LocalDate desde, LocalDate hasta, Long espacioId, boolean conLiberadas);

    // GET /reservas/espacio/{espacioId}?fecha=: ocupacion del dia (solo las RESERVADA)
    List<Reserva> findByEspacioIdAndFechaAndEstadoOrderByHoraInicioAsc(Long espacioId, LocalDate fecha,
            EstadoReserva estado);
}
