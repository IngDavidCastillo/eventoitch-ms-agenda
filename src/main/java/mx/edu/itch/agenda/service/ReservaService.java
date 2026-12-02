package mx.edu.itch.agenda.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import mx.edu.itch.agenda.client.AsistenciaClient;
import mx.edu.itch.agenda.client.EspaciosClient;
import mx.edu.itch.agenda.dto.AsistenciaDiasRequestDTO;
import mx.edu.itch.agenda.dto.DisponibilidadResponseDTO;
import mx.edu.itch.agenda.dto.ReservaRequestDTO;
import mx.edu.itch.agenda.dto.ReservaResponseDTO;
import mx.edu.itch.agenda.dto.ReservaVariosDiasRequestDTO;
import mx.edu.itch.agenda.entity.EstadoReserva;
import mx.edu.itch.agenda.entity.Reserva;
import mx.edu.itch.agenda.exception.ConflictoException;
import mx.edu.itch.agenda.exception.RecursoNoEncontradoException;
import mx.edu.itch.agenda.exception.ValidacionException;
import mx.edu.itch.agenda.mapper.ReservaMapper;
import mx.edu.itch.agenda.repository.ReservaRepository;

/**
 * Reglas de negocio de las reservas (contrato, seccion 9).
 * La regla principal: un espacio no se puede reservar dos veces en horarios que se cruzan (Escenario 1).
 */
@Service
public class ReservaService {

    private static final Logger log = LoggerFactory.getLogger(ReservaService.class);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    /** Zona del campus: "hoy" y "ahora" se calculan con la hora de Mexico, no la del servidor. */
    private static final ZoneId ZONA = ZoneId.of("America/Mexico_City");

    /** Tope de dias en una sola reserva de varios dias (un mes). */
    private static final int MAX_DIAS = 31;

    private final ReservaRepository reservaRepository;
    private final ReservaMapper reservaMapper;
    private final EspaciosClient espaciosClient;
    private final AsistenciaClient asistenciaClient;
    /** Para guardar primero y avisar a ms-asistencia despues (ver liberar y actualizar). */
    private final TransactionTemplate transaccion;
    private final boolean validarEspacio;
    /** Minutos libres que deben quedar entre dos reservas del mismo espacio para preparar la sala. */
    private final int margenMinutos;

    public ReservaService(ReservaRepository reservaRepository, ReservaMapper reservaMapper,
            EspaciosClient espaciosClient, AsistenciaClient asistenciaClient, TransactionTemplate transaccion,
            @Value("${espacios.validar:true}") boolean validarEspacio,
            @Value("${agenda.margen-minutos:30}") int margenMinutos) {
        this.reservaRepository = reservaRepository;
        this.reservaMapper = reservaMapper;
        this.espaciosClient = espaciosClient;
        this.asistenciaClient = asistenciaClient;
        this.transaccion = transaccion;
        this.validarEspacio = validarEspacio;
        this.margenMinutos = Math.max(0, margenMinutos);
        if (!validarEspacio) {
            log.warn("ESPACIOS_VALIDAR=false: no se consulta ms-espacios antes de reservar (solo para pruebas locales)");
        }
    }

    /**
     * POST: reserva un espacio para un evento. Pasos:
     * 1) revisar horas y fecha, 2) revisar el espacio en ms-espacios,
     * 3) bloquear las reservas de ese espacio y dia, 4) buscar traslapes, 5) guardar.
     */
    @Transactional
    public ReservaResponseDTO crear(ReservaRequestDTO dto, String authorization, Long usuarioId) {
        validarHorario(dto.getFecha(), dto.getHoraInicio(), dto.getHoraFin());
        revisarEspacio(dto.getEspacioId(), authorization);

        revisarTraslapes(dto.getEspacioId(), dto.getFecha(), dto.getHoraInicio(), dto.getHoraFin(), null);
        Reserva nueva = reservaMapper.toEntity(dto);
        nueva.setEstado(EstadoReserva.RESERVADA);
        nueva.setCreadaPor(usuarioId);
        return reservaMapper.toResponse(reservaRepository.save(nueva));
    }

    /**
     * POST /varios-dias: el mismo espacio y horario en cada dia de fechaInicio a fechaFin.
     * Se guarda una reserva por dia. Es todo o nada: si algun dia choca, responde 409 con
     * todos los dias que chocan y no guarda ninguno.
     */
    @Transactional
    public List<ReservaResponseDTO> crearVariosDias(ReservaVariosDiasRequestDTO dto, String authorization, Long usuarioId) {
        if (dto.getFechaFin().isBefore(dto.getFechaInicio())) {
            throw new ValidacionException("fechaFin no puede ser antes que fechaInicio");
        }
        long dias = ChronoUnit.DAYS.between(dto.getFechaInicio(), dto.getFechaFin()) + 1;
        if (dias > MAX_DIAS) {
            throw new ValidacionException("Se pueden reservar como maximo " + MAX_DIAS + " dias seguidos (pediste " + dias + ")");
        }
        validarHorario(dto.getFechaInicio(), dto.getHoraInicio(), dto.getHoraFin());
        revisarEspacio(dto.getEspacioId(), authorization);

        // Se bloquea y revisa cada dia en orden, juntando todos los choques para avisarlos de una vez
        List<LocalDate> fechas = dto.getFechaInicio().datesUntil(dto.getFechaFin().plusDays(1)).toList();
        List<Reserva> conflictos = new ArrayList<>();
        for (LocalDate fecha : fechas) {
            reservaRepository.bloquearDia(dto.getEspacioId(), fecha);
            conflictos.addAll(reservaRepository.buscarConflictos(dto.getEspacioId(), fecha,
                    conMargenAntes(dto.getHoraInicio()), conMargenDespues(dto.getHoraFin()), null));
        }
        if (!conflictos.isEmpty()) {
            long diasOcupados = conflictos.stream().map(Reserva::getFecha).distinct().count();
            throw new ConflictoException("El espacio ya esta ocupado (o sin los " + margenMinutos
                    + " min de preparacion) en " + diasOcupados + " de los " + dias
                    + " dias; no se guardo ninguna reserva", conflictos.stream().map(this::describirConFecha).toList());
        }

        List<Reserva> nuevas = fechas.stream().map(fecha -> {
            Reserva reserva = new Reserva();
            reserva.setEventoId(dto.getEventoId());
            reserva.setEspacioId(dto.getEspacioId());
            reserva.setFecha(fecha);
            reserva.setHoraInicio(dto.getHoraInicio());
            reserva.setHoraFin(dto.getHoraFin());
            reserva.setEstado(EstadoReserva.RESERVADA);
            reserva.setCreadaPor(usuarioId);
            return reserva;
        }).toList();
        return reservaRepository.saveAll(nuevas).stream().map(reservaMapper::toResponse).toList();
    }

    /**
     * GET /disponibilidad: solo consulta, no aparta nada. Tambien cuenta como conflicto una reserva
     * que no deja los minutos de preparacion (margenMinutos) antes o despues.
     */
    @Transactional(readOnly = true)
    public DisponibilidadResponseDTO consultarDisponibilidad(Long espacioId, LocalDate fecha,
            LocalTime horaInicio, LocalTime horaFin) {
        if (!horaFin.isAfter(horaInicio)) {
            throw new ValidacionException("horaFin debe ser mayor que horaInicio");
        }
        List<ReservaResponseDTO> conflictos = reservaRepository
                .buscarConflictos(espacioId, fecha, conMargenAntes(horaInicio), conMargenDespues(horaFin), null)
                .stream().map(reservaMapper::toResponse).toList();
        return new DisponibilidadResponseDTO(conflictos.isEmpty(), conflictos, margenMinutos);
    }

    @Transactional(readOnly = true)
    public ReservaResponseDTO buscarPorId(Long id) {
        return reservaMapper.toResponse(obtener(id));
    }

    /** Todas las reservas de un evento, incluidas las LIBERADA. Si no tiene, lista vacia (200). */
    @Transactional(readOnly = true)
    public List<ReservaResponseDTO> buscarPorEvento(Long eventoId) {
        return reservaRepository.findByEventoIdOrderByFechaAscHoraInicioAsc(eventoId)
                .stream().map(reservaMapper::toResponse).toList();
    }

    /**
     * GET /mias: las reservas que hizo este usuario desde una fecha (por defecto hoy), RESERVADA y LIBERADA,
     * ordenadas por fecha y hora. Las reservas viejas sin creadaPor no salen aqui.
     */
    @Transactional(readOnly = true)
    public List<ReservaResponseDTO> buscarMias(Long usuarioId, LocalDate desde) {
        LocalDate inicio = desde != null ? desde : LocalDate.now(ZONA);
        return reservaRepository.findByCreadaPorAndFechaGreaterThanEqualOrderByFechaAscHoraInicioAsc(usuarioId, inicio)
                .stream().map(reservaMapper::toResponse).toList();
    }

    /** Maximo de dias que se pueden pedir de golpe en GET /reservas?desde=&hasta= (un poco mas de 3 meses). */
    static final long MAX_DIAS_RANGO = 100;

    /**
     * GET /reservas?desde=&hasta=: las reservas de un rango en una sola consulta, ordenadas por fecha y hora.
     * Por defecto solo las RESERVADA; con conLiberadas=true tambien las LIBERADA.
     */
    @Transactional(readOnly = true)
    public List<ReservaResponseDTO> buscarRango(LocalDate desde, LocalDate hasta, Long espacioId, boolean conLiberadas) {
        if (hasta.isBefore(desde)) {
            throw new ValidacionException("La fecha 'hasta' no puede ser antes de 'desde'");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(desde, hasta) > MAX_DIAS_RANGO) {
            throw new ValidacionException("El rango no puede ser de mas de " + MAX_DIAS_RANGO + " dias");
        }
        return reservaRepository.buscarRango(desde, hasta, espacioId, conLiberadas)
                .stream().map(reservaMapper::toResponse).toList();
    }

    /** Ocupacion de un espacio en un dia: solo las RESERVADA, ordenadas por hora. */
    @Transactional(readOnly = true)
    public List<ReservaResponseDTO> buscarOcupacion(Long espacioId, LocalDate fecha) {
        return reservaRepository
                .findByEspacioIdAndFechaAndEstadoOrderByHoraInicioAsc(espacioId, fecha, EstadoReserva.RESERVADA)
                .stream().map(reservaMapper::toResponse).toList();
    }

    /*
     * Liberar y mover avisan a ms-asistencia (contrato, seccion 9, "Aviso a ms-asistencia").
     * Por eso no usan @Transactional en el metodo: primero se guarda el cambio en una transaccion
     * (transaccion.execute) y, ya guardado y con los candados de la base soltados, se llama a ms-asistencia.
     * Asi, si ms-asistencia tarda o falla, no se queda bloqueada la agenda y el cambio no se pierde.
     */

    /**
     * PUT: reprogramar (otra fecha u horario) o cambiar de espacio.
     * El eventoId no cambia, y una reserva LIBERADA ya no se puede mover (409).
     * Si cambio la FECHA, se le avisa a ms-asistencia (cambiar solo la hora o el espacio no cambia los dias).
     */
    public ReservaResponseDTO actualizar(Long id, ReservaRequestDTO dto, String authorization) {
        Cambio<ReservaResponseDTO> cambio = transaccion.execute(estado -> {
            Reserva reserva = obtener(id);
            if (reserva.getEstado() == EstadoReserva.LIBERADA) {
                throw new ConflictoException("La reserva " + id + " ya esta LIBERADA; crea una nueva");
            }
            if (!reserva.getEventoId().equals(dto.getEventoId())) {
                throw new ValidacionException("La reserva " + id + " es del evento " + reserva.getEventoId()
                        + "; no se puede pasar a otro evento");
            }
            validarHorario(dto.getFecha(), dto.getHoraInicio(), dto.getHoraFin());
            revisarEspacio(dto.getEspacioId(), authorization);

            revisarTraslapes(dto.getEspacioId(), dto.getFecha(), dto.getHoraInicio(), dto.getHoraFin(), id);
            boolean cambioFecha = !reserva.getFecha().equals(dto.getFecha());
            reservaMapper.copiarHorario(dto, reserva);
            ReservaResponseDTO respuesta = reservaMapper.toResponse(reservaRepository.save(reserva));
            return new Cambio<>(respuesta, reserva.getEventoId(), cambioFecha ? diasVigentes(reserva.getEventoId()) : null);
        });
        Boolean avisado = avisarAsistencia(cambio, authorization);
        cambio.respuesta().setAsistenciaActualizada(avisado);
        return cambio.respuesta();
    }

    /**
     * PATCH /liberar: el evento se cancelo y el horario queda libre. La fila no se borra.
     * Si ya estaba LIBERADA responde igual (asi ms-eventos puede reintentar sin error) y no se avisa otra vez.
     * Una reserva que ya se llevo a cabo (RESERVADA con horaFin pasada) no se libera: 409. Si se liberara,
     * ms-asistencia dejaria de contar ese dia y bajaria el % de asistencia de quienes si fueron.
     */
    public ReservaResponseDTO liberar(Long id, String authorization) {
        Cambio<ReservaResponseDTO> cambio = transaccion.execute(estado -> {
            Reserva reserva = obtener(id);
            if (ReservaMapper.yaConcluyo(reserva)) {
                throw new ConflictoException("La reserva " + id + " ya se llevo a cabo (" + reserva.getFecha() + " de "
                        + reserva.getHoraInicio().format(HORA) + " a " + reserva.getHoraFin().format(HORA)
                        + "); ya no se puede liberar");
            }
            boolean estabaReservada = reserva.getEstado() == EstadoReserva.RESERVADA;
            reserva.setEstado(EstadoReserva.LIBERADA);
            ReservaResponseDTO respuesta = reservaMapper.toResponse(reservaRepository.save(reserva));
            return new Cambio<>(respuesta, reserva.getEventoId(),
                    estabaReservada ? diasVigentes(reserva.getEventoId()) : null);
        });
        cambio.respuesta().setAsistenciaActualizada(avisarAsistencia(cambio, authorization));
        return cambio.respuesta();
    }

    /**
     * PATCH /evento/{eventoId}/liberar: se cancelo un evento de varios dias y se liberan sus reservas que
     * TODAVIA NO EMPIEZAN. Las que ya pasaron o estan en curso se quedan RESERVADA: ese dia si se llevo a cabo
     * (pudo haber asistencia), asi ms-asistencia lo sigue contando en "vigentes".
     * Devuelve todas las reservas del evento. 404 si el evento no tiene reservas.
     * Si se libero alguna, se avisa a ms-asistencia con los dias que quedan.
     */
    public List<ReservaResponseDTO> liberarPorEvento(Long eventoId, String authorization) {
        Cambio<List<ReservaResponseDTO>> cambio = transaccion.execute(estado -> {
            List<Reserva> reservas = reservaRepository.findByEventoIdOrderByFechaAscHoraInicioAsc(eventoId);
            if (reservas.isEmpty()) {
                throw new RecursoNoEncontradoException("El evento " + eventoId + " no tiene reservas");
            }
            LocalDateTime ahora = LocalDateTime.now(ZONA);
            List<Reserva> aLiberar = reservas.stream()
                    .filter(r -> r.getEstado() == EstadoReserva.RESERVADA)
                    .filter(r -> r.getFecha().atTime(r.getHoraInicio()).isAfter(ahora))
                    .toList();
            aLiberar.forEach(r -> r.setEstado(EstadoReserva.LIBERADA));
            if (!aLiberar.isEmpty()) {
                reservaRepository.saveAll(aLiberar);
            }
            List<ReservaResponseDTO> respuesta = reservas.stream().map(reservaMapper::toResponse).toList();
            return new Cambio<>(respuesta, eventoId, aLiberar.isEmpty() ? null : diasVigentes(eventoId));
        });
        Boolean avisado = avisarAsistencia(cambio, authorization);
        cambio.respuesta().forEach(r -> r.setAsistenciaActualizada(avisado));
        return cambio.respuesta();
    }

    /**
     * Lo que sale de la transaccion de liberar o mover: la respuesta y, si hay que avisar a ms-asistencia,
     * los dias vigentes del evento (dias = null significa que no cambio nada y no se avisa).
     */
    private record Cambio<T>(T respuesta, Long eventoId, AsistenciaDiasRequestDTO dias) {
    }

    /** Dias que el evento todavia tiene RESERVADA (sin repetir y en orden). */
    private AsistenciaDiasRequestDTO diasVigentes(Long eventoId) {
        return AsistenciaDiasRequestDTO.de(reservaRepository
                .findByEventoIdAndEstadoOrderByFechaAsc(eventoId, EstadoReserva.RESERVADA).stream()
                .map(Reserva::getFecha).toList());
    }

    /** null si no hay que avisar (no cambio nada o ASISTENCIA_AVISAR=false); true/false si se aviso. */
    private Boolean avisarAsistencia(Cambio<?> cambio, String authorization) {
        if (cambio.dias() == null) {
            return null;
        }
        return asistenciaClient.actualizarDias(cambio.eventoId(), cambio.dias(), authorization);
    }

    private Reserva obtener(Long id) {
        return reservaRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe una reserva con id " + id));
    }

    /**
     * horaFin mayor que horaInicio, la fecha no puede estar en el pasado y, si es hoy,
     * la hora de inicio no puede haber pasado ya (400). Se usa la hora de Chilpancingo.
     */
    private void validarHorario(LocalDate fecha, LocalTime horaInicio, LocalTime horaFin) {
        if (!horaFin.isAfter(horaInicio)) {
            throw new ValidacionException("horaFin debe ser mayor que horaInicio");
        }
        LocalDate hoy = LocalDate.now(ZONA);
        if (fecha.isBefore(hoy)) {
            throw new ValidacionException("La fecha " + fecha + " ya paso; no se puede reservar en el pasado");
        }
        LocalTime ahora = LocalTime.now(ZONA);
        if (fecha.isEqual(hoy) && !horaInicio.isAfter(ahora)) {
            throw new ValidacionException("La hora de inicio " + horaInicio.format(HORA) + " de hoy ya paso (son las "
                    + ahora.format(HORA) + "); elige una hora mas tarde u otro dia");
        }
    }

    private void revisarEspacio(Long espacioId, String authorization) {
        if (validarEspacio) {
            espaciosClient.validarParaReservar(espacioId, authorization);
        }
    }

    /**
     * Primero bloquea las reservas de ese espacio y dia (SELECT ... FOR UPDATE): si otra peticion
     * esta reservando lo mismo, esta espera a que termine. Despues busca las que se cruzan.
     */
    private void revisarTraslapes(Long espacioId, LocalDate fecha, LocalTime horaInicio, LocalTime horaFin,
            Long excluirId) {
        reservaRepository.bloquearDia(espacioId, fecha);

        List<Reserva> conflictos = reservaRepository.buscarConflictos(espacioId, fecha,
                conMargenAntes(horaInicio), conMargenDespues(horaFin), excluirId);
        if (!conflictos.isEmpty()) {
            Reserva primera = conflictos.stream()
                    .filter(r -> r.getHoraInicio().isBefore(horaFin) && r.getHoraFin().isAfter(horaInicio))
                    .findFirst().orElse(conflictos.get(0));
            String mensaje;
            if (primera.getHoraInicio().isBefore(horaFin) && primera.getHoraFin().isAfter(horaInicio)) {
                mensaje = "El espacio ya esta reservado de " + primera.getHoraInicio().format(HORA)
                        + " a " + primera.getHoraFin().format(HORA) + " en esa fecha";
            } else if (!primera.getHoraFin().isAfter(horaInicio)) {
                // La otra reserva termina antes, pero no deja el tiempo de preparacion
                mensaje = "Entre reservas del mismo espacio se dejan " + margenMinutos
                        + " min para preparar la sala: hay una que termina a las " + primera.getHoraFin().format(HORA)
                        + ", puedes empezar desde las " + primera.getHoraFin().plusMinutes(margenMinutos).format(HORA);
            } else {
                // La otra reserva empieza despues, pero muy pegada
                mensaje = "Entre reservas del mismo espacio se dejan " + margenMinutos
                        + " min para preparar la sala: hay una que empieza a las " + primera.getHoraInicio().format(HORA)
                        + ", la tuya debe terminar a mas tardar a las "
                        + primera.getHoraInicio().minusMinutes(margenMinutos).format(HORA);
            }
            List<String> detalles = conflictos.stream()
                    .map(r -> "Reserva " + r.getId() + " del evento " + r.getEventoId() + ": "
                            + r.getHoraInicio().format(HORA) + " a " + r.getHoraFin().format(HORA))
                    .toList();
            throw new ConflictoException(mensaje, detalles);
        }
    }

    /** Inicio menos el margen, sin pasar de las 00:00 (para no dar la vuelta al dia anterior). */
    private LocalTime conMargenAntes(LocalTime horaInicio) {
        return horaInicio.toSecondOfDay() < margenMinutos * 60 ? LocalTime.MIN : horaInicio.minusMinutes(margenMinutos);
    }

    /** Fin mas el margen, sin pasar de las 23:59:59 (para no dar la vuelta al dia siguiente). */
    private LocalTime conMargenDespues(LocalTime horaFin) {
        return LocalTime.MAX.toSecondOfDay() - horaFin.toSecondOfDay() < margenMinutos * 60
                ? LocalTime.MAX : horaFin.plusMinutes(margenMinutos);
    }

    /** "2026-11-11: reserva 5 del evento 2, de 10:00 a 12:00" */
    private String describirConFecha(Reserva r) {
        return r.getFecha() + ": reserva " + r.getId() + " del evento " + r.getEventoId() + ", de "
                + r.getHoraInicio().format(HORA) + " a " + r.getHoraFin().format(HORA);
    }
}
