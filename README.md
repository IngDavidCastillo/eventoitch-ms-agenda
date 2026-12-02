# ms-agenda

Microservicio de EventoITCH que reserva un espacio para un evento en una fecha y horario. Rechaza con **409** cualquier reserva que se cruce con otra del mismo espacio (Escenario 1) y libera el horario cuando el evento se cancela (Escenario 4). Lo consume **ms-eventos**, consulta a **ms-espacios**, valida la sesión con **ms-autenticacion** y avisa a **ms-asistencia** cuando cambian los días de un evento.

- Java 21 · Spring Boot · Spring Data JPA · MySQL 8 · Spring Security + JWT · Lombok
- Puerto local: **8086**
- Base de datos: `db_agenda` (MySQL 8), tabla `reservas`
- Despliegue: Docker (Render)

## Cómo correrlo local

> **Llaves:** el micro no arranca si `JWT_SECRET` es débil (menos de 32 caracteres, muy repetitiva o un texto de ejemplo como el de arriba). Genera una al azar en PowerShell con `[Convert]::ToBase64String((1..48 | % { Get-Random -Max 256 }))`.

1. Crea `src/main/resources/application-local.properties` (está en `.gitignore`, no se sube):

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/db_agenda?createDatabaseIfNotExist=true&serverTimezone=America/Mexico_City
spring.datasource.username=root
spring.datasource.password=TU_PASSWORD
jwt.secret=LA_MISMA_LLAVE_QUE_MS_AUTENTICACION
# Si ms-espacios no está corriendo, para probar:
# espacios.validar=false
# Si ms-asistencia no está corriendo, para no esperar su respuesta:
# asistencia.avisar=false
```

2. Arranca `ms-usuarios` y `ms-autenticacion` (ms-agenda le pregunta a ms-autenticacion si la sesión sigue activa).
3. Ejecuta `MsAgendaApplication` desde Eclipse (o `mvnw spring-boot:run`).
4. Pide un token en ms-autenticacion (`POST http://localhost:8082/api/v1/auth/login`) con un usuario ORGANIZADOR o ADMINISTRADOR.

Con Docker:

```bash
docker build -t ms-agenda .
docker run -p 8086:8086 -e DB_URL=... -e DB_USERNAME=... -e DB_PASSWORD=... -e JWT_SECRET=... -e AUTH_URL=... -e EUREKA_ENABLED=true -e EUREKA_URL=... ms-agenda
```

## Variables de entorno

| Variable | Ejemplo | Para qué |
| --- | --- | --- |
| `PORT` | `8086` | Puerto (Render lo asigna solo) |
| `DB_URL` | `jdbc:mysql://host:3306/db_agenda` | Base de datos |
| `DB_USERNAME` / `DB_PASSWORD` | (secreto) | Usuario de MySQL |
| `JWT_SECRET` | (secreto, 32+ caracteres) | La misma llave de todo el equipo |
| `AUTH_URL` | `http://localhost:8082` | URL de ms-autenticacion (para `/validar`) |
| `AUTH_VALIDAR_SESION` | `true` | `false` solo revisa firma y expiración del token |
| `AUTH_VALIDAR_CACHE_SEGUNDOS` | `30` | Segundos que se recuerda una sesión ya validada (no pregunta a ms-autenticacion en cada petición). `0` = preguntar siempre |
| `ESPACIOS_SERVICIO` | `ms-espacios` | Nombre de ms-espacios (Roberta) en Eureka |
| `ESPACIOS_VALIDAR` | `true` | `false` solo para probar sin ms-espacios |
| `ASISTENCIA_SERVICIO` | `ms-asistencia` | Nombre de ms-asistencia (Andrea) en Eureka |
| `ASISTENCIA_AVISAR` | `true` | `false` no le avisa a ms-asistencia al liberar o mover |
| `AGENDA_MARGEN_MINUTOS` | `30` | Minutos libres entre reservas del mismo espacio (`0` lo apaga) |
| `CORS_ORIGENES` | `http://localhost:5173` | Frontends permitidos |
| `EUREKA_ENABLED` / `EUREKA_URL` | `false` | Registro en Eureka |
| `EUREKA_PREFER_IP` | `true` | Registrarse en Eureka con la IP (se elige sola la de Wi-Fi o Ethernet; se ignoran VirtualBox, Hyper-V, WSL, Bluetooth). En la nube `false` |

## Endpoints

| Método | Ruta | Quién puede | Respuesta |
| --- | --- | --- | --- |
| POST | `/api/v1/reservas` | ORGANIZADOR, ADMINISTRADOR | 201; 400; 404 (espacio no existe o dado de baja); 409 (traslape, margen o MANTENIMIENTO); 503 (ms-espacios caído) |
| POST | `/api/v1/reservas/varios-dias` | ORGANIZADOR, ADMINISTRADOR | 201 + una reserva por día; 400; 409 (todo o nada) |
| GET | `/api/v1/reservas/disponibilidad?espacioId=&fecha=&horaInicio=&horaFin=` | Autenticado | 200 con `disponible`, `conflictos` y `margenMinutos` |
| GET | `/api/v1/reservas/mias?desde=` | Autenticado | 200 + las reservas que hizo el usuario del token |
| GET | `/api/v1/reservas/{id}` | Autenticado | 200 o 404 |
| GET | `/api/v1/reservas/evento/{eventoId}` | Autenticado | 200 + lista (vacía si no tiene) |
| GET | `/api/v1/reservas?desde=&hasta=[&espacioId=][&conLiberadas=true]` | Autenticado | 200 + reservas del rango en una sola consulta (máx. 100 días; 400 si el rango no es válido) |
| GET | `/api/v1/reservas/espacio/{espacioId}?fecha=` | Autenticado | 200 + reservas RESERVADA del día |
| PUT | `/api/v1/reservas/{id}` | ORGANIZADOR, ADMINISTRADOR | 200 (+ `asistenciaActualizada` si cambió la fecha); 400; 404; 409 (traslape o reserva LIBERADA) |
| PATCH | `/api/v1/reservas/{id}/liberar` | ORGANIZADOR, ADMINISTRADOR | 200 + `asistenciaActualizada` (si ya estaba LIBERADA, también 200); 409 si ya se llevó a cabo (`concluida: true`) |
| PATCH | `/api/v1/reservas/evento/{eventoId}/liberar` | ORGANIZADOR, ADMINISTRADOR | 200 + lista (cada una con `asistenciaActualizada`), o 404 si el evento no tiene reservas. Solo libera las que **no han empezado**; las que ya pasaron o están en curso se quedan `RESERVADA` (sí se llevaron a cabo) |

Ejemplo de reserva:

```json
{ "eventoId": 3, "espacioId": 9, "fecha": "2026-10-30", "horaInicio": "10:00", "horaFin": "12:00" }
```

Respuesta 201:

```json
{ "id": 1, "eventoId": 3, "espacioId": 9, "fecha": "2026-10-30", "horaInicio": "10:00", "horaFin": "12:00", "estado": "RESERVADA", "fechaCreacion": "2026-10-24T10:15:30", "creadaPor": 5 }
```

Ejemplo de varios días:

```json
{ "eventoId": 4, "espacioId": 10, "fechaInicio": "2026-11-10", "fechaFin": "2026-11-12", "horaInicio": "10:00", "horaFin": "12:00" }
```

## Reglas

- Dos reservas chocan si son del mismo espacio y fecha, ambas `RESERVADA`, y `nuevaInicio < existenteFin` y `nuevaFin > existenteInicio`.
- **Margen de preparación:** entre dos reservas del mismo espacio y día deben quedar 30 minutos libres (`AGENDA_MARGEN_MINUTOS`). Una de 12:00 después de otra que termina a las 12:00 responde 409 y el mensaje dice desde qué hora sí se puede.
- `horaFin` debe ser mayor que `horaInicio`, la fecha no puede estar en el pasado y, si es hoy, la hora de inicio no puede haber pasado (400). Se usa la hora de `America/Mexico_City`.
- Antes de reservar se consulta a ms-espacios (por Eureka): si no existe o está dado de baja → 404; si está en `MANTENIMIENTO` → 409; si no responde → 503.
- Antes de revisar el traslape se bloquean (`SELECT ... FOR UPDATE`) las reservas de ese espacio y día, para que dos peticiones al mismo tiempo no creen una doble reserva.
- **Varios días:** una reserva por día de `fechaInicio` a `fechaFin` (máximo 31). Si algún día choca, no se guarda ninguna y el 409 lista cada día en conflicto.
- Liberar no borra la fila: cambia `estado` a `LIBERADA` y el horario queda libre. Una reserva LIBERADA ya no se puede mover (409).
- **Sesión:** cada petición pregunta a ms-autenticacion (`/validar`) si la sesión sigue activa; un token cerrado (logout o inactividad) recibe 401.
- **Aviso a ms-asistencia:** al liberar un día, cancelar todo el evento o mover una reserva de fecha, se le manda `PATCH /api/v1/asistencias/evento/{eventoId}/dias` con los días que siguen vigentes, `{ "vigentes": ["2026-11-10", "2026-11-12"] }` (o `[]` si se canceló todo), reenviando el token. Primero se guarda el cambio y después se avisa: si ms-asistencia no responde, la reserva queda igual y la respuesta trae `asistenciaActualizada: false`.

## Documentación (Swagger)

Con el servicio corriendo, abre **http://localhost:8086/swagger-ui.html**: ahí están todas las rutas, los DTOs y los códigos de respuesta. Para probar una ruta protegida, da clic en **Authorize** y pega el token de `POST /api/v1/auth/login` (sin la palabra `Bearer`). El JSON de la API está en `/v3/api-docs`. `SWAGGER_HABILITADO=false` lo apaga.

## Pruebas

- **Unitarias:** `mvnw test`. Incluye la **regla de traslape y el margen de preparación** con la tabla de la sección 9 del contrato, usando la consulta real sobre una base H2 en memoria (solo existe durante la prueba, no toca MySQL), y el aviso a ms-asistencia (service y cliente con un ms-asistencia falso).
- **Postman:** `postman/EventoITCH - ms-agenda.postman_collection.json`. Impórtala, escribe la contraseña del ADMIN en la variable `password` (columna *Current value*) y corre la colección completa con **Run collection**.

## Despliegue en la nube

**Docker en Render** (plan gratis) con **TiDB Cloud Starter** (gratis, compatible con MySQL, AWS us-east-1). Se usó TiDB en lugar de Aiven (17-nov-2026); el código no cambió.

1. En Render: New › Web Service › repositorio `eventoitch-ms-agenda` (rama `main`). Render detecta el `Dockerfile` (compila con Maven y Java 21 sin correr pruebas).
2. Health Check Path: `/actuator/health`. El plan gratis se duerme a los 15 min sin uso y tarda cerca de 1 min en despertar.
3. Base: en TiDB Cloud, Create Resource › Starter (límite de gasto $0) › Connect › Generate Password. No se usa la base `sys`: `createDatabaseIfNotExist=true` crea `db_agenda` sola. TiDB exige conexión cifrada y soporta el `SELECT ... FOR UPDATE` que evita dobles reservas.
4. Mientras ms-espacios y ms-asistencia no estén en la nube: `ESPACIOS_VALIDAR=false` y `ASISTENCIA_AVISAR=false` (con `true` cada reserva respondería 503). Cuando suban, se cambian a `true`.

Variables comunes (además de las de la tabla de arriba):

| Variable | Valor en la nube |
| --- | --- |
| `DB_URL` | `jdbc:mysql://gateway01.us-east-1.prod.aws.tidbcloud.com:4000/db_agenda?sslMode=VERIFY_IDENTITY&createDatabaseIfNotExist=true&serverTimezone=America/Mexico_City` |
| `DB_USERNAME` / `DB_PASSWORD` | Los de la pantalla Connect de TiDB (el usuario termina en `.root`) |
| `JWT_SECRET` | La misma llave de todo el equipo (nunca en el código) |
| `AUTH_URL` | `https://app-da385a8b-7643-44a4-bbcd-17e19d0061f3.cleverapps.io` |
| `EUREKA_ENABLED` / `EUREKA_URL` | `true` / `https://eventoitch-eureka.onrender.com/eureka` |
| `EUREKA_PREFER_IP` / `EUREKA_HTTP` / `EUREKA_HTTPS` | `false` / `false` / `true` (se registra con su nombre público y https:443) |
| `EUREKA_HOSTNAME` | `eventoitch-ms-agenda.onrender.com` |
| `CORS_ORIGENES` | `http://localhost:5173,https://eventoitch-front.vercel.app` |

`PORT` lo pone el proveedor solo. Las pruebas no se corren al construir en la nube (`-DskipTests`): necesitan la base y ya corren en GitHub Actions.

**Apagar y prender:** no hace falta; Render y TiDB son gratis y Render lo duerme solo. Para despertarlo antes de una prueba, abrir `/actuator/health` y esperar cerca de 1 min.

## URL pública

https://eventoitch-ms-agenda.onrender.com (salud: `/actuator/health`)
