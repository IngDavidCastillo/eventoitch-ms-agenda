package mx.edu.itch.agenda.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import mx.edu.itch.agenda.client.AsistenciaClient;
import mx.edu.itch.agenda.client.EspaciosClient;
import mx.edu.itch.agenda.dto.ReservaRequestDTO;
import mx.edu.itch.agenda.dto.ReservaResponseDTO;
import mx.edu.itch.agenda.dto.ReservaVariosDiasRequestDTO;
import mx.edu.itch.agenda.entity.EstadoReserva;
import mx.edu.itch.agenda.entity.Reserva;
import mx.edu.itch.agenda.exception.ConflictoException;
import mx.edu.itch.agenda.mapper.ReservaMapper;
import mx.edu.itch.agenda.repository.ReservaRepository;

/**
 * Regla de traslape y margen de preparacion (contrato, seccion 9, Escenario 1).
 *
 * Usa la consulta REAL del repository (buscarConflictos y bloquearDia) contra una base H2 en memoria:
 * se crea al empezar cada prueba y se borra al terminar, no toca MySQL.
 * ms-espacios y ms-asistencia no se llaman (validarEspacio = false y un mock).
 */
@DataJpaTest(properties = { "eureka.client.enabled=false", "spring.cloud.discovery.enabled=false" })
class TraslapeReservasTest {

    /** Una fecha futura cualquiera (la agenda no deja reservar en el pasado). */
    static final LocalDate FECHA = LocalDate.now().plusDays(30);
    static final long ESPACIO = 10L;

    @Autowired
    ReservaRepository reservaRepository;
    @Autowired
    PlatformTransactionManager transactionManager;

    ReservaService service;

    @BeforeEach
    void preparar() {
        service = new ReservaService(reservaRepository, new ReservaMapper(), mock(EspaciosClient.class),
                mock(AsistenciaClient.class), new TransactionTemplate(transactionManager), false, 30);
        // La reserva que ya existe en todos los casos: espacio 10, de 10:00 a 12:00
        guardar(ESPACIO, FECHA, "10:00", "12:00", EstadoReserva.RESERVADA);
    }

    private Reserva guardar(long espacio, LocalDate fecha, String inicio, String fin, EstadoReserva estado) {
        Reserva r = new Reserva();
        r.setEventoId(3L);
        r.setEspacioId(espacio);
        r.setFecha(fecha);
        r.setHoraInicio(LocalTime.parse(inicio));
        r.setHoraFin(LocalTime.parse(fin));
        r.setEstado(estado);
        return reservaRepository.saveAndFlush(r);
    }

    private ReservaRequestDTO peticion(long espacio, LocalDate fecha, String inicio, String fin) {
        ReservaRequestDTO dto = new ReservaRequestDTO();
        dto.setEventoId(4L);
        dto.setEspacioId(espacio);
        dto.setFecha(fecha);
        dto.setHoraInicio(LocalTime.parse(inicio));
        dto.setHoraFin(LocalTime.parse(fin));
        return dto;
    }

    /** La tabla de la seccion 9 del contrato, tal cual (con la existente de 10:00 a 12:00). */
    @ParameterizedTest(name = "{0}-{1}: {3}")
    @CsvSource({
            "11:00, 13:00, true,  se cruza el final",
            "09:00, 10:30, true,  se cruza el inicio",
            "10:30, 11:30, true,  queda dentro",
            "09:00, 13:00, true,  la cubre completa",
            "12:00, 14:00, true,  pegada: no deja los 30 min de preparacion",
            "12:30, 14:30, false, deja los 30 min de preparacion",
            "07:00, 09:30, false, termina 30 min antes",
            "07:00, 09:31, true,  termina 29 min antes"
    })
    void tablaDelContrato(String inicio, String fin, boolean choca, String caso) {
        ReservaRequestDTO nueva = peticion(ESPACIO, FECHA, inicio, fin);
        if (choca) {
            assertThatThrownBy(() -> service.crear(nueva, "Bearer x", 1L)).isInstanceOf(ConflictoException.class);
        } else {
            assertThat(service.crear(nueva, "Bearer x", 1L).getEstado()).isEqualTo(EstadoReserva.RESERVADA);
        }
    }

    @Test
    void unaLiberadaYaNoOcupa() {
        reservaRepository.deleteAll();
        guardar(ESPACIO, FECHA, "10:00", "12:00", EstadoReserva.LIBERADA);

        ReservaResponseDTO r = service.crear(peticion(ESPACIO, FECHA, "10:00", "12:00"), "Bearer x", 1L);

        assertThat(r.getEstado()).isEqualTo(EstadoReserva.RESERVADA);
    }

    @Test
    void otroEspacioUOtroDiaNoChocan() {
        assertThat(service.crear(peticion(ESPACIO + 1, FECHA, "10:00", "12:00"), "Bearer x", 1L)).isNotNull();
        assertThat(service.crear(peticion(ESPACIO, FECHA.plusDays(1), "10:00", "12:00"), "Bearer x", 1L)).isNotNull();
    }

    @Test
    void elMensajeDiceConQueHorarioChoca() {
        assertThatThrownBy(() -> service.crear(peticion(ESPACIO, FECHA, "11:00", "13:00"), "Bearer x", 1L))
                .isInstanceOf(ConflictoException.class)
                .hasMessage("El espacio ya esta reservado de 10:00 a 12:00 en esa fecha");
    }

    @Test
    void siSoloFaltaElMargenElMensajeDiceDesdeCuando() {
        assertThatThrownBy(() -> service.crear(peticion(ESPACIO, FECHA, "12:00", "14:00"), "Bearer x", 1L))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("termina a las 12:00, puedes empezar desde las 12:30");
        assertThatThrownBy(() -> service.crear(peticion(ESPACIO, FECHA, "08:00", "10:00"), "Bearer x", 1L))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("la tuya debe terminar a mas tardar a las 09:30");
    }

    @Test
    void alMoverseNoChocaConsigoMisma() {
        Reserva otra = guardar(ESPACIO, FECHA, "15:00", "17:00", EstadoReserva.RESERVADA);

        // Mover 15:00-17:00 a 15:30-17:30 se cruza con ella misma, pero eso no cuenta (excluirId)
        ReservaResponseDTO movida = service.actualizar(otra.getId(), peticionDelEvento3(ESPACIO, FECHA, "15:30", "17:30"), "Bearer x");

        assertThat(movida.getHoraInicio()).isEqualTo(LocalTime.of(15, 30));
    }

    @Test
    void variosDiasEsTodoONada() {
        ReservaVariosDiasRequestDTO dto = new ReservaVariosDiasRequestDTO();
        dto.setEventoId(4L);
        dto.setEspacioId(ESPACIO);
        dto.setFechaInicio(FECHA.minusDays(1));
        dto.setFechaFin(FECHA.plusDays(1)); // 3 dias; el de en medio choca
        dto.setHoraInicio(LocalTime.of(11, 0));
        dto.setHoraFin(LocalTime.of(13, 0));

        assertThatThrownBy(() -> service.crearVariosDias(dto, "Bearer x", 1L))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("1 de los 3 dias");
        // No se guardo ninguna: solo sigue la que ya existia
        List<Reserva> todas = reservaRepository.findAll();
        assertThat(todas).hasSize(1);
    }

    private ReservaRequestDTO peticionDelEvento3(long espacio, LocalDate fecha, String inicio, String fin) {
        ReservaRequestDTO dto = peticion(espacio, fecha, inicio, fin);
        dto.setEventoId(3L);
        return dto;
    }
}
