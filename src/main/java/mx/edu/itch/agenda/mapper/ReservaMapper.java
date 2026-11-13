package mx.edu.itch.agenda.mapper;

import org.springframework.stereotype.Component;

import mx.edu.itch.agenda.dto.ReservaRequestDTO;
import mx.edu.itch.agenda.dto.ReservaResponseDTO;
import mx.edu.itch.agenda.entity.Reserva;

/**
 * Convierte entre la entidad Reserva y sus DTOs.
 */
@Component
public class ReservaMapper {

    public Reserva toEntity(ReservaRequestDTO dto) {
        Reserva reserva = new Reserva();
        reserva.setEventoId(dto.getEventoId());
        copiarHorario(dto, reserva);
        return reserva;
    }

    /** Copia espacio, fecha y horas sobre una reserva que ya existe (PUT: reprogramar o cambiar de espacio). */
    public void copiarHorario(ReservaRequestDTO dto, Reserva reserva) {
        reserva.setEspacioId(dto.getEspacioId());
        reserva.setFecha(dto.getFecha());
        reserva.setHoraInicio(dto.getHoraInicio());
        reserva.setHoraFin(dto.getHoraFin());
    }

    public ReservaResponseDTO toResponse(Reserva reserva) {
        ReservaResponseDTO dto = new ReservaResponseDTO();
        dto.setId(reserva.getId());
        dto.setEventoId(reserva.getEventoId());
        dto.setEspacioId(reserva.getEspacioId());
        dto.setFecha(reserva.getFecha());
        dto.setHoraInicio(reserva.getHoraInicio());
        dto.setHoraFin(reserva.getHoraFin());
        dto.setEstado(reserva.getEstado());
        dto.setFechaCreacion(reserva.getFechaCreacion());
        dto.setCreadaPor(reserva.getCreadaPor());
        return dto;
    }
}
