package mx.edu.itch.agenda.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import mx.edu.itch.agenda.entity.EstadoReserva;
import mx.edu.itch.agenda.entity.Reserva;

/** GET /reservas?desde=&hasta=: una sola consulta trae el rango, filtra por espacio y por estado. */
@DataJpaTest(properties = { "eureka.client.enabled=false", "spring.cloud.discovery.enabled=false" })
class ReservaRangoTest {

    @Autowired
    private ReservaRepository repo;

    private Reserva nueva(long espacio, String fecha, int hora, EstadoReserva estado) {
        Reserva r = new Reserva();
        r.setEventoId(1L);
        r.setEspacioId(espacio);
        r.setFecha(LocalDate.parse(fecha));
        r.setHoraInicio(LocalTime.of(hora, 0));
        r.setHoraFin(LocalTime.of(hora + 1, 0));
        r.setEstado(estado);
        return repo.save(r);
    }

    @BeforeEach
    void datos() {
        nueva(1, "2026-12-01", 10, EstadoReserva.RESERVADA);
        nueva(2, "2026-12-01", 8, EstadoReserva.RESERVADA);
        nueva(1, "2026-12-15", 9, EstadoReserva.LIBERADA);
        nueva(3, "2026-12-31", 7, EstadoReserva.RESERVADA);
        nueva(1, "2027-01-02", 9, EstadoReserva.RESERVADA); // fuera del rango
    }

    @Test
    void soloReservadasDelRangoOrdenadas() {
        List<Reserva> r = repo.buscarRango(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), null, false);
        assertThat(r).extracting(x -> x.getEspacioId() + "@" + x.getFecha() + " " + x.getHoraInicio())
                .containsExactly("2@2026-12-01 08:00", "1@2026-12-01 10:00", "3@2026-12-31 07:00");
    }

    @Test
    void conLiberadasYPorEspacio() {
        assertThat(repo.buscarRango(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), null, true)).hasSize(4);
        assertThat(repo.buscarRango(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"), 1L, true))
                .extracting(Reserva::getEstado)
                .containsExactly(EstadoReserva.RESERVADA, EstadoReserva.LIBERADA);
    }
}
