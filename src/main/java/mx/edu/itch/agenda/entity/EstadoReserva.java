package mx.edu.itch.agenda.entity;

/**
 * RESERVADA: el espacio esta ocupado en ese horario.
 * LIBERADA: el evento se cancelo o se movio y el horario queda libre (la fila no se borra).
 * Nombres acordados con ms-eventos (contrato de Roberta, 20 de octubre de 2026).
 */
public enum EstadoReserva {
    RESERVADA,
    LIBERADA
}
