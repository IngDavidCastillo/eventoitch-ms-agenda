package mx.edu.itch.agenda.controller;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.edu.itch.agenda.config.UsuarioAutenticado;
import mx.edu.itch.agenda.dto.DisponibilidadResponseDTO;
import mx.edu.itch.agenda.dto.ReservaRequestDTO;
import mx.edu.itch.agenda.dto.ReservaResponseDTO;
import mx.edu.itch.agenda.dto.ReservaVariosDiasRequestDTO;
import mx.edu.itch.agenda.service.ReservaService;

/**
 * Endpoints de /api/v1/reservas (contrato, seccion 9).
 * Quien puede usar cada uno se define en SecurityConfig.
 */
@RestController
@RequestMapping("/api/v1/reservas")
@RequiredArgsConstructor
public class ReservaController {

    private final ReservaService reservaService;

    /**
     * ORGANIZADOR o ADMINISTRADOR (lo llama ms-eventos al registrar un evento, Escenario 1).
     * El header Authorization se reenvia a ms-espacios para consultar el espacio.
     */
    @PostMapping
    public ResponseEntity<ReservaResponseDTO> crear(@Valid @RequestBody ReservaRequestDTO dto,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reservaService.crear(dto, authorization, usuario.usuarioId()));
    }

    /**
     * ORGANIZADOR o ADMINISTRADOR: el mismo espacio y horario de fechaInicio a fechaFin (una reserva por dia).
     * Si algun dia choca, responde 409 y no guarda ninguno.
     */
    @PostMapping("/varios-dias")
    public ResponseEntity<List<ReservaResponseDTO>> crearVariosDias(@Valid @RequestBody ReservaVariosDiasRequestDTO dto,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reservaService.crearVariosDias(dto, authorization, usuario.usuarioId()));
    }

    /**
     * Cualquier usuario con sesion: las reservas que hizo el dueno del token, desde una fecha (hoy si no se manda).
     * /api/v1/reservas/mias?desde=2026-11-12
     */
    @GetMapping("/mias")
    public List<ReservaResponseDTO> mias(@AuthenticationPrincipal UsuarioAutenticado usuario,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde) {
        return reservaService.buscarMias(usuario.usuarioId(), desde);
    }

    /** /api/v1/reservas/disponibilidad?espacioId=9&fecha=2026-10-20&horaInicio=10:00&horaFin=12:00 */
    @GetMapping("/disponibilidad")
    public DisponibilidadResponseDTO disponibilidad(@RequestParam Long espacioId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam @DateTimeFormat(pattern = "HH:mm") LocalTime horaInicio,
            @RequestParam @DateTimeFormat(pattern = "HH:mm") LocalTime horaFin) {
        return reservaService.consultarDisponibilidad(espacioId, fecha, horaInicio, horaFin);
    }

    @GetMapping("/{id}")
    public ReservaResponseDTO buscarPorId(@PathVariable Long id) {
        return reservaService.buscarPorId(id);
    }

    /** Lo usa ms-eventos al cancelar: lee id y estado de cada reserva (Escenario 4). */
    @GetMapping("/evento/{eventoId}")
    public List<ReservaResponseDTO> buscarPorEvento(@PathVariable Long eventoId,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        List<ReservaResponseDTO> reservas = reservaService.buscarPorEvento(eventoId);
        // Ruta publica: sin sesion no se dice quien hizo la reserva (dato personal)
        if (usuario == null) {
            reservas.forEach(r -> r.setCreadaPor(null));
        }
        return reservas;
    }

    /**
     * Reservas de un rango en una sola peticion: /api/v1/reservas?desde=2026-12-01&hasta=2026-12-31
     * Opcionales: espacioId (solo ese espacio) y conLiberadas=true (incluye las LIBERADA). Maximo 100 dias.
     */
    @GetMapping
    public List<ReservaResponseDTO> buscarRango(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long espacioId,
            @RequestParam(defaultValue = "false") boolean conLiberadas) {
        return reservaService.buscarRango(desde, hasta, espacioId, conLiberadas);
    }

    /** Ocupacion del dia: /api/v1/reservas/espacio/9?fecha=2026-10-20 */
    @GetMapping("/espacio/{espacioId}")
    public List<ReservaResponseDTO> buscarOcupacion(@PathVariable Long espacioId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
        return reservaService.buscarOcupacion(espacioId, fecha);
    }

    /** ORGANIZADOR o ADMINISTRADOR: reprogramar o cambiar de espacio. */
    @PutMapping("/{id}")
    public ReservaResponseDTO actualizar(@PathVariable Long id, @Valid @RequestBody ReservaRequestDTO dto,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return reservaService.actualizar(id, dto, authorization);
    }

    /**
     * ORGANIZADOR o ADMINISTRADOR: el evento se cancelo y el horario queda libre.
     * El header Authorization se reenvia a ms-asistencia para avisarle los dias que quedan.
     */
    @PatchMapping("/{id}/liberar")
    public ReservaResponseDTO liberar(@PathVariable Long id,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return reservaService.liberar(id, authorization);
    }

    /** ORGANIZADOR o ADMINISTRADOR: libera todas las reservas de un evento (por ejemplo, las de varios dias). */
    @PatchMapping("/evento/{eventoId}/liberar")
    public List<ReservaResponseDTO> liberarPorEvento(@PathVariable Long eventoId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return reservaService.liberarPorEvento(eventoId, authorization);
    }
}
