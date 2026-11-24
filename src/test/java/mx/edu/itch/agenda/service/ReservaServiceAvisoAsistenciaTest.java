package mx.edu.itch.agenda.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import mx.edu.itch.agenda.client.AsistenciaClient;
import mx.edu.itch.agenda.client.EspaciosClient;
import mx.edu.itch.agenda.dto.AsistenciaDiasRequestDTO;
import mx.edu.itch.agenda.dto.ReservaRequestDTO;
import mx.edu.itch.agenda.dto.ReservaResponseDTO;
import mx.edu.itch.agenda.entity.EstadoReserva;
import mx.edu.itch.agenda.entity.Reserva;
import mx.edu.itch.agenda.exception.ConflictoException;
import mx.edu.itch.agenda.mapper.ReservaMapper;
import mx.edu.itch.agenda.repository.ReservaRepository;

/**
 * Aviso a ms-asistencia al liberar o mover reservas (contrato, seccion 9).
 * Prueba unitaria: sin base de datos ni otros microservicios (Mockito).
 */
@ExtendWith(MockitoExtension.class)
class ReservaServiceAvisoAsistenciaTest {

    static final String TOKEN = "Bearer token-de-prueba";
    static final LocalDate DIA1 = LocalDate.now().plusDays(10);
    static final LocalDate DIA2 = DIA1.plusDays(1);
    static final LocalDate DIA3 = DIA1.plusDays(2);

    @Mock
    ReservaRepository reservaRepository;
    @Mock
    EspaciosClient espaciosClient;
    @Mock
    AsistenciaClient asistenciaClient;
    @Mock
    TransactionTemplate transaccion;

    ReservaService service;

    @BeforeEach
    void preparar() {
        // La "transaccion" de prueba solo ejecuta el bloque
        lenient().when(transaccion.execute(any())).thenAnswer(inv -> ((TransactionCallback<?>) inv.getArgument(0)).doInTransaction(null));
        service = new ReservaService(reservaRepository, new ReservaMapper(), espaciosClient, asistenciaClient,
                transaccion, false, 30);
    }

    private Reserva reserva(long id, LocalDate fecha, EstadoReserva estado) {
        Reserva r = new Reserva();
        r.setId(id);
        r.setEventoId(4L);
        r.setEspacioId(10L);
        r.setFecha(fecha);
        r.setHoraInicio(LocalTime.of(10, 0));
        r.setHoraFin(LocalTime.of(12, 0));
        r.setEstado(estado);
        return r;
    }

    @Test
    void liberarUnDiaMandaLosDiasQueQuedan() {
        Reserva dia2 = reserva(2, DIA2, EstadoReserva.RESERVADA);
        when(reservaRepository.findById(2L)).thenReturn(Optional.of(dia2));
        when(reservaRepository.save(dia2)).thenReturn(dia2);
        when(reservaRepository.findByEventoIdAndEstadoOrderByFechaAsc(4L, EstadoReserva.RESERVADA))
                .thenReturn(List.of(reserva(1, DIA1, EstadoReserva.RESERVADA), reserva(3, DIA3, EstadoReserva.RESERVADA)));
        when(asistenciaClient.actualizarDias(eq(4L), any(), eq(TOKEN))).thenReturn(true);

        ReservaResponseDTO respuesta = service.liberar(2L, TOKEN);

        ArgumentCaptor<AsistenciaDiasRequestDTO> dias = ArgumentCaptor.forClass(AsistenciaDiasRequestDTO.class);
        verify(asistenciaClient).actualizarDias(eq(4L), dias.capture(), eq(TOKEN));
        assertThat(dias.getValue().vigentes()).containsExactly(DIA1.toString(), DIA3.toString());
        assertThat(respuesta.getEstado()).isEqualTo(EstadoReserva.LIBERADA);
        assertThat(respuesta.getAsistenciaActualizada()).isTrue();
    }

    @Test
    void unaReservaQueYaSeLlevoACaboNoSeLibera() {
        Reserva ayer = reserva(2, LocalDate.now().minusDays(1), EstadoReserva.RESERVADA);
        when(reservaRepository.findById(2L)).thenReturn(Optional.of(ayer));

        assertThatThrownBy(() -> service.liberar(2L, TOKEN))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("ya se llevo a cabo");
        assertThat(ayer.getEstado()).isEqualTo(EstadoReserva.RESERVADA);
        verify(reservaRepository, never()).save(any());
        verify(asistenciaClient, never()).actualizarDias(anyLong(), any(), any());
    }

    @Test
    void laRespuestaDiceSiYaConcluyo() {
        ReservaMapper mapper = new ReservaMapper();
        assertThat(mapper.toResponse(reserva(1, LocalDate.now().minusDays(1), EstadoReserva.RESERVADA)).isConcluida()).isTrue();
        assertThat(mapper.toResponse(reserva(1, DIA1, EstadoReserva.RESERVADA)).isConcluida()).isFalse();
        // Una liberada no "se llevo a cabo", aunque su fecha ya haya pasado
        assertThat(mapper.toResponse(reserva(1, LocalDate.now().minusDays(1), EstadoReserva.LIBERADA)).isConcluida()).isFalse();
    }

    @Test
    void siYaEstabaLiberadaNoSeVuelveAAvisar() {
        Reserva dia2 = reserva(2, DIA2, EstadoReserva.LIBERADA);
        when(reservaRepository.findById(2L)).thenReturn(Optional.of(dia2));
        when(reservaRepository.save(dia2)).thenReturn(dia2);

        ReservaResponseDTO respuesta = service.liberar(2L, TOKEN);

        verify(asistenciaClient, never()).actualizarDias(anyLong(), any(), any());
        assertThat(respuesta.getAsistenciaActualizada()).isNull();
    }

    @Test
    void siAsistenciaNoRespondeLaReservaQuedaLiberadaIgual() {
        Reserva dia2 = reserva(2, DIA2, EstadoReserva.RESERVADA);
        when(reservaRepository.findById(2L)).thenReturn(Optional.of(dia2));
        when(reservaRepository.save(dia2)).thenReturn(dia2);
        when(reservaRepository.findByEventoIdAndEstadoOrderByFechaAsc(4L, EstadoReserva.RESERVADA)).thenReturn(List.of());
        when(asistenciaClient.actualizarDias(eq(4L), any(), eq(TOKEN))).thenReturn(false);

        ReservaResponseDTO respuesta = service.liberar(2L, TOKEN);

        assertThat(dia2.getEstado()).isEqualTo(EstadoReserva.LIBERADA);
        assertThat(respuesta.getAsistenciaActualizada()).isFalse();
    }

    @Test
    void cancelarTodoElEventoMandaListaVaciaYMarcaCadaReserva() {
        List<Reserva> reservas = List.of(reserva(1, DIA1, EstadoReserva.RESERVADA), reserva(2, DIA2, EstadoReserva.RESERVADA));
        when(reservaRepository.findByEventoIdOrderByFechaAscHoraInicioAsc(4L)).thenReturn(reservas);
        when(reservaRepository.saveAll(reservas)).thenReturn(reservas);
        when(reservaRepository.findByEventoIdAndEstadoOrderByFechaAsc(4L, EstadoReserva.RESERVADA)).thenReturn(List.of());
        when(asistenciaClient.actualizarDias(eq(4L), any(), eq(TOKEN))).thenReturn(true);

        List<ReservaResponseDTO> respuesta = service.liberarPorEvento(4L, TOKEN);

        ArgumentCaptor<AsistenciaDiasRequestDTO> dias = ArgumentCaptor.forClass(AsistenciaDiasRequestDTO.class);
        verify(asistenciaClient).actualizarDias(eq(4L), dias.capture(), eq(TOKEN));
        assertThat(dias.getValue().vigentes()).isEmpty();
        assertThat(respuesta).hasSize(2).allSatisfy(r -> {
            assertThat(r.getEstado()).isEqualTo(EstadoReserva.LIBERADA);
            assertThat(r.getAsistenciaActualizada()).isTrue();
        });
    }

    @Test
    void cancelarElEventoNoLiberaLosDiasQueYaPasaron() {
        // Evento de 3 dias: ayer ya se llevo a cabo, los otros dos faltan
        Reserva ayer = reserva(1, LocalDate.now().minusDays(1), EstadoReserva.RESERVADA);
        Reserva d2 = reserva(2, DIA1, EstadoReserva.RESERVADA);
        Reserva d3 = reserva(3, DIA2, EstadoReserva.RESERVADA);
        when(reservaRepository.findByEventoIdOrderByFechaAscHoraInicioAsc(4L)).thenReturn(List.of(ayer, d2, d3));
        when(reservaRepository.findByEventoIdAndEstadoOrderByFechaAsc(4L, EstadoReserva.RESERVADA)).thenReturn(List.of(ayer));
        when(asistenciaClient.actualizarDias(eq(4L), any(), eq(TOKEN))).thenReturn(true);

        List<ReservaResponseDTO> respuesta = service.liberarPorEvento(4L, TOKEN);

        verify(reservaRepository).saveAll(List.of(d2, d3));
        assertThat(ayer.getEstado()).isEqualTo(EstadoReserva.RESERVADA);
        assertThat(respuesta).extracting(ReservaResponseDTO::getEstado)
                .containsExactly(EstadoReserva.RESERVADA, EstadoReserva.LIBERADA, EstadoReserva.LIBERADA);
        ArgumentCaptor<AsistenciaDiasRequestDTO> dias = ArgumentCaptor.forClass(AsistenciaDiasRequestDTO.class);
        verify(asistenciaClient).actualizarDias(eq(4L), dias.capture(), eq(TOKEN));
        assertThat(dias.getValue().vigentes()).containsExactly(ayer.getFecha().toString());
    }

    @Test
    void siTodoElEventoYaPasoNoSeLiberaNadaNiSeAvisa() {
        Reserva ayer = reserva(1, LocalDate.now().minusDays(1), EstadoReserva.RESERVADA);
        when(reservaRepository.findByEventoIdOrderByFechaAscHoraInicioAsc(4L)).thenReturn(List.of(ayer));

        List<ReservaResponseDTO> respuesta = service.liberarPorEvento(4L, TOKEN);

        verify(reservaRepository, never()).saveAll(any());
        verify(asistenciaClient, never()).actualizarDias(anyLong(), any(), any());
        assertThat(respuesta).singleElement().satisfies(r -> {
            assertThat(r.getEstado()).isEqualTo(EstadoReserva.RESERVADA);
            assertThat(r.getAsistenciaActualizada()).isNull();
        });
    }

    @Test
    void moverDeFechaAvisaConLosDiasNuevos() {
        Reserva dia1 = reserva(1, DIA1, EstadoReserva.RESERVADA);
        LocalDate nuevaFecha = DIA1.plusDays(7);
        when(reservaRepository.findById(1L)).thenReturn(Optional.of(dia1));
        when(reservaRepository.save(dia1)).thenReturn(dia1);
        when(reservaRepository.findByEventoIdAndEstadoOrderByFechaAsc(4L, EstadoReserva.RESERVADA))
                .thenReturn(List.of(reserva(2, DIA2, EstadoReserva.RESERVADA), dia1)); // dia1 ya trae la fecha nueva
        when(asistenciaClient.actualizarDias(eq(4L), any(), eq(TOKEN))).thenReturn(true);

        ReservaResponseDTO respuesta = service.actualizar(1L, peticion(nuevaFecha, 10), TOKEN);

        ArgumentCaptor<AsistenciaDiasRequestDTO> dias = ArgumentCaptor.forClass(AsistenciaDiasRequestDTO.class);
        verify(asistenciaClient).actualizarDias(eq(4L), dias.capture(), eq(TOKEN));
        assertThat(dias.getValue().vigentes()).containsExactly(DIA2.toString(), nuevaFecha.toString());
        assertThat(respuesta.getAsistenciaActualizada()).isTrue();
    }

    @Test
    void moverSoloLaHoraNoAvisa() {
        Reserva dia1 = reserva(1, DIA1, EstadoReserva.RESERVADA);
        when(reservaRepository.findById(1L)).thenReturn(Optional.of(dia1));
        when(reservaRepository.save(dia1)).thenReturn(dia1);

        ReservaResponseDTO respuesta = service.actualizar(1L, peticion(DIA1, 16), TOKEN);

        verify(asistenciaClient, never()).actualizarDias(anyLong(), any(), any());
        assertThat(respuesta.getAsistenciaActualizada()).isNull();
        assertThat(respuesta.getHoraInicio()).isEqualTo(LocalTime.of(16, 0));
    }

    @Test
    void losDiasVigentesSalenSinRepetirYEnOrden() {
        AsistenciaDiasRequestDTO dto = AsistenciaDiasRequestDTO.de(List.of(DIA3, DIA1, DIA3, DIA2));
        assertThat(dto.vigentes()).containsExactly(DIA1.toString(), DIA2.toString(), DIA3.toString());
        assertThat(DIA1.toString()).matches("\\d{4}-\\d{2}-\\d{2}");
    }

    private ReservaRequestDTO peticion(LocalDate fecha, int hora) {
        ReservaRequestDTO dto = new ReservaRequestDTO();
        dto.setEventoId(4L);
        dto.setEspacioId(10L);
        dto.setFecha(fecha);
        dto.setHoraInicio(LocalTime.of(hora, 0));
        dto.setHoraFin(LocalTime.of(hora + 2, 0));
        return dto;
    }
}
