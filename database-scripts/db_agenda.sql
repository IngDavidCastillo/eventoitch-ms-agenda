-- =====================================================================
-- EventoITCH · ms-agenda · base de datos db_agenda (MySQL 8 / TiDB)
-- Reservas de espacios por evento, fecha y horario.
-- espacio_id -> ms-espacios, evento_id -> ms-eventos y creada_por ->
-- db_usuarios.usuarios.id son referencias LOGICAS a otros microservicios
-- (cada uno con su propia base), por eso no llevan llave foranea.
-- El traslape de horarios en el mismo espacio lo valida el servicio con
-- bloqueo (SELECT ... FOR UPDATE).
-- =====================================================================

CREATE DATABASE IF NOT EXISTS db_agenda
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE db_agenda;

CREATE TABLE IF NOT EXISTS reservas (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    evento_id       BIGINT       NOT NULL,   -- -> ms-eventos
    espacio_id      BIGINT       NOT NULL,   -- -> ms-espacios
    fecha           DATE         NOT NULL,
    hora_inicio     TIME(0)      NOT NULL,
    hora_fin        TIME(0)      NOT NULL,
    estado          ENUM('LIBERADA','RESERVADA') NOT NULL,
    creada_por      BIGINT       NULL,       -- -> db_usuarios.usuarios.id
    fecha_creacion  DATETIME(6)  NOT NULL,
    CONSTRAINT pk_reservas PRIMARY KEY (id),
    CONSTRAINT ck_reservas_horario CHECK (hora_fin > hora_inicio),
    INDEX idx_reservas_espacio_fecha (espacio_id, fecha),
    INDEX idx_reservas_fecha (fecha, hora_inicio),
    INDEX idx_reservas_evento (evento_id, fecha),
    INDEX idx_reservas_creada_por (creada_por, fecha)
) ENGINE=InnoDB;
