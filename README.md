# ms-agenda

Microservicio de EventoITCH que reserva un espacio para un evento en una fecha y horario. Rechaza con **409** cualquier reserva que se cruce con otra del mismo espacio (Escenario 1) y libera el horario cuando el evento se cancela (Escenario 4). Lo consume **ms-eventos** y consulta a **ms-espacios**.

- Puerto local: **8086**
- Base de datos: `db_agenda` (MySQL 8), tabla `reservas`
- Despliegue: Docker (Render)

## Cómo correrlo local

1. Crea `src/main/resources/application-local.properties` (está en `.gitignore`, no se sube):

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/db_agenda?createDatabaseIfNotExist=true&serverTimezone=America/Mexico_City
spring.datasource.username=root
spring.datasource.password=TU_PASSWORD
jwt.secret=LA_MISMA_LLAVE_QUE_MS_AUTENTICACION
# Si ms-espacios no está corriendo, para probar:
# espacios.validar=false
```

2. Ejecuta `MsAgendaApplication` desde Eclipse (o `mvnw spring-boot:run`).
3. Pide un token en ms-autenticacion (`POST http://localhost:8082/api/v1/auth/login`) con un usuario ORGANIZADOR o ADMINISTRADOR.

Con Docker:

```bash
docker build -t ms-agenda .
docker run -p 8086:8086 -e DB_URL=... -e DB_USERNAME=... -e DB_PASSWORD=... -e JWT_SECRET=... -e ESPACIOS_URL=... ms-agenda
```

## Variables de entorno

| Variable | Ejemplo | Para qué |
| --- | --- | --- |
| `PORT` | `8086` | Puerto (Render lo asigna solo) |
| `DB_URL` | `jdbc:mysql://host:3306/db_agenda` | Base de datos |
| `DB_USERNAME` / `DB_PASSWORD` | (secreto) | Usuario de MySQL |
| `JWT_SECRET` | (secreto, 32+ caracteres) | La misma llave de todo el equipo |
| `ESPACIOS_URL` | `http://localhost:8085` | URL de ms-espacios (Roberta) |
| `ESPACIOS_VALIDAR` | `true` | `false` solo para probar sin ms-espacios |
| `CORS_ORIGENES` | `http://localhost:5173` | Frontends permitidos |
| `EUREKA_ENABLED` / `EUREKA_URL` | `false` | Registro en Eureka |

## Endpoints

| Método | Ruta | Quién puede | Respuesta |
| --- | --- | --- | --- |
| POST | `/api/v1/reservas` | ORGANIZADOR, ADMINISTRADOR | 201; 400; 404 (espacio no existe o dado de baja); 409 (traslape o MANTENIMIENTO); 503 (ms-espacios caído) |
| GET | `/api/v1/reservas/disponibilidad?espacioId=&fecha=&horaInicio=&horaFin=` | Autenticado | 200 con `disponible` y `conflictos` |
| GET | `/api/v1/reservas/{id}` | Autenticado | 200 o 404 |
| GET | `/api/v1/reservas/evento/{eventoId}` | Autenticado | 200 + lista (vacía si no tiene) |
| GET | `/api/v1/reservas/espacio/{espacioId}?fecha=` | Autenticado | 200 + reservas RESERVADA del día |
| PUT | `/api/v1/reservas/{id}` | ORGANIZADOR, ADMINISTRADOR | 200; 400; 404; 409 (traslape o reserva LIBERADA) |
| PATCH | `/api/v1/reservas/{id}/liberar` | ORGANIZADOR, ADMINISTRADOR | 200 (si ya estaba LIBERADA, también 200) |

Ejemplo de reserva:

```json
{ "eventoId": 3, "espacioId": 9, "fecha": "2026-10-30", "horaInicio": "10:00", "horaFin": "12:00" }
```

Respuesta 201:

```json
{ "id": 1, "eventoId": 3, "espacioId": 9, "fecha": "2026-10-30", "horaInicio": "10:00", "horaFin": "12:00", "estado": "RESERVADA", "fechaCreacion": "2026-10-24T10:15:30" }
```

## Reglas

- Dos reservas chocan si son del mismo espacio y fecha, ambas `RESERVADA`, y `nuevaInicio < existenteFin` y `nuevaFin > existenteInicio`. Una que empieza justo cuando otra termina sí se permite.
- `horaFin` debe ser mayor que `horaInicio` y la fecha no puede estar en el pasado (400).
- Antes de reservar se bloquean (`SELECT ... FOR UPDATE`) las reservas de ese espacio y día, para que dos peticiones al mismo tiempo no creen una doble reserva.
- Liberar no borra la fila: cambia `estado` a `LIBERADA` y el horario queda libre.

## URL pública

Pendiente (Render).
