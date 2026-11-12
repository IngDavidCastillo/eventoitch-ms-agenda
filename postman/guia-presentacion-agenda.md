# Presentar ms-agenda con Postman (paso a paso)

Colección: **EventoITCH - ms-agenda (APIs)** (el archivo `EventoITCH - ms-agenda APIs.postman_collection.json`, en `ms-agenda\postman`).

## 0. Antes de que llegue la maestra
1. Revisa que MySQL esté encendido.
2. Abre `ms-agenda\src\main\resources\application-local.properties` y revisa la línea `espacios.validar`:
   - Si el **ms-espacios de Roberta NO está corriendo**, pon `espacios.validar=false`. Si la dejas en `true`, el POST responde **503** ("ms-espacios no responde").
   - Si sí está corriendo, déjala en `true` y usa un `espacioId` que exista en su servicio.
3. En Eclipse corre **ms-usuarios**, **ms-autenticacion** y **ms-agenda** (los tres; agenda le pregunta a autenticación si tu sesión sigue activa).
   - Para enseñar la inactividad rápido, en `ms-autenticacion\src\main\resources\application-local.properties` agrega `jwt.inactividad-minutos=2` y reinicia ms-autenticacion. Sin esa línea son 15 minutos.
   - **Ojo:** con 2 minutos, si te quedas platicando más de 2 minutos sin mandar nada, la siguiente petición da 401. No pasa nada: manda `0. Login` y sigue. Por eso la prueba de inactividad (paso 10) déjala al final.
4. En Postman abre la colección, pestaña **Variables**, y en `password` escribe la contraseña del ADMIN en la columna **Current value**. Guarda con Ctrl+S.

> Cada petición tiene su pestaña **Body** (lo que mandas) y abajo la respuesta con su **código** (201, 409…). Eso es lo que le enseñas.

---

## 1. Login (token)
**Petición:** `0. Login (primero este)` → **Send**.
- Responde **200** con el `token`.
- **Qué decir:** "Primero pido un token JWT a ms-autenticacion. Postman lo guarda solo y todas las peticiones de agenda lo mandan en el header Authorization: Bearer."

## 2. Crear una reserva
**Petición:** `1. Crear reserva` (espacio 9, de 10:00 a 12:00) → **Send**.
- Responde **201 Created** con `id`, `estado: "RESERVADA"`.
- **Qué decir:** "Reservo el espacio 9 para el evento 3, de 10 a 12."

## 3. La regla principal: no se pueden cruzar dos reservas (409)
En la misma petición `1. Crear reserva`, en el **Body** cambia las horas y manda cada caso:

| Body (horaInicio – horaFin) | Responde | Por qué |
|---|---|---|
| `11:00` – `13:00` | **409 Conflict** | Se cruza con el final de 10–12 |
| `09:00` – `10:30` | **409** | Se cruza con el inicio |
| `09:00` – `13:00` | **409** | La cubre completa |
| `12:00` – `13:00` | **201** | Empieza justo cuando la otra termina: sí se permite |

- En el 409 enséñale el `message` y los `detalles` (dice con qué reserva choca).
- **Qué decir:** "Antes de guardar, el servicio busca reservas del mismo espacio y día que se crucen. Si hay una, responde 409 y no guarda nada."
- **Ojo:** al terminar regresa el Body a `10:00` – `12:00`.

## 4. Validaciones (400)
En `1. Crear reserva`, cambia el Body y manda:
- `horaFin` antes que `horaInicio` (ej. `14:00` – `13:00`) → **400** "horaFin debe ser mayor que horaInicio".
- `fecha` en el pasado (ej. `"2025-01-10"`) → **400** "ya paso; no se puede reservar en el pasado".
- Quita la línea de `espacioId` → **400** (campo obligatorio).

## 5. Consultas
- `2. Ver disponibilidad` → **200** con `disponible: false` y la lista de `conflictos` (porque de 10 a 12 ya está ocupado).
- `3. Buscar reserva por id` → **200** con la reserva del paso 2.
- `4. Reservas de un evento` → **200** con las reservas del evento 3.
- `5. Ocupación de un espacio en un día` → **200** con lo que está reservado ese día en el espacio 9.

## 6. Mover la reserva (PUT)
`6. Mover reserva` (la pasa a 15:00 – 17:00) → **200** con el horario nuevo.
- **Qué decir:** "Si el evento cambia de horario, se mueve la reserva. También revisa que el nuevo horario no choque."

## 7. Liberar la reserva (PATCH)
`7. Liberar reserva` → **200** con `estado: "LIBERADA"`.
- **Qué decir:** "Cuando se cancela un evento, la reserva no se borra: cambia a LIBERADA y el horario queda libre."
- Para demostrarlo: vuelve a mandar `5. Ocupación de un espacio en un día`. La liberada ya no aparece, porque solo se muestran las RESERVADA.

> Nota: los pasos 3, 6 y 7 usan la **última** reserva que creaste con 201 (Postman guarda su id solo).

## 8. Seguridad (401)
En cualquier petición (por ejemplo `5. Ocupación`), ve a la pestaña **Authorization**:
- Elige **No Auth** → **Send** → **401** (sin token no entra).
- Regresa a **Inherit auth from parent**. Ahora ve a la colección, pestaña **Variables**, y en `token` borra unas letras → **Send** → **401** "El token es invalido".
- Vuelve a mandar `0. Login` para tener un token bueno otra vez.

## 9. Corrección 1: reservar varios días
**Petición:** `8. Reservar varios días` → **Send**.
```json
{
  "eventoId": 4,
  "espacioId": 10,
  "fechaInicio": "{{fecha}}",
  "fechaFin": "{{fechaFin}}",
  "horaInicio": "10:00",
  "horaFin": "12:00"
}
```
- Responde **201** con una lista de **3 reservas**, una por día, todas de 10 a 12.
- **Qué decir:** "Un evento que dura varios días se reserva de una vez. Se guarda una reserva por día con el mismo horario."
- **Si un día choca:** vuelve a mandar la misma petición → **409** "El espacio ya esta ocupado en 3 de los 3 dias; no se guardo ninguna reserva", y en `detalles` dice qué día choca. **Qué decir:** "Es todo o nada: si un solo día está ocupado, no guarda ninguno."
- Validaciones: pon `fechaFin` antes que `fechaInicio` → **400**. Más de 31 días → **400**.
- **Para limpiar:** `9. Liberar todas las reservas de un evento` → **200**, las 3 quedan `LIBERADA`.

## 10. Corrección 2: la sesión se cierra si no se usa
**Qué decir:** "El token ya no vale solo por su fecha. Cada vez que lo uso, ms-autenticacion guarda la hora de mi última actividad. Si pasan N minutos sin usarlo, la sesión se cierra y tengo que iniciar sesión otra vez. Mientras lo sigo usando, no se cierra."
1. `0. Login` → **200**.
2. `10. Validar sesión (actividad)` → **200**. Enséñale `ultimaActividad` (ahora) e `inactivaEn` (ahora + N minutos).
3. Mándala otra vez: `inactivaEn` **se recorre**. Eso es "cuando se usa, se activa".
4. Ahora espera más de N minutos **sin mandar nada** (con `jwt.inactividad-minutos=2`, espera 3 minutos).
5. Manda `5. Ocupación de un espacio en un día` → **401** "La sesion se cerro por inactividad (2 minutos sin usarse), inicia sesion de nuevo".
6. Manda `0. Login` otra vez y todo vuelve a funcionar.

**Logout:** `11. Cerrar sesión (logout)` → **204**. Después cualquier petición de agenda con ese token → **401**.

**Dónde está en el código:**
- `ms-autenticacion` → `AuthService.validar()`: revisa `ultima_actividad` en la tabla `credenciales`; si ya pasó el tiempo borra `token_activo` (401), si no, la actualiza.
- `ms-agenda` → `JwtAuthFilter` + `AuthClient`: en cada petición le pregunta a ms-autenticacion `GET /api/v1/auth/validar`. Por eso usar la agenda también cuenta como actividad.

---

### Si algo falla
- **401 en todo:** no hiciste el Login, o falta la contraseña en Variables.
- **503 al crear:** `espacios.validar` está en `true` y ms-espacios no está corriendo (ver paso 0).
- **409 en el paso 2:** esa reserva ya existe de una prueba anterior. Libérala o cambia el `espacioId` en el Body.
- **"Could not send request":** ms-agenda no está corriendo en Eclipse (puerto 8086).
- **401 "No se pudo validar la sesion: ms-autenticacion no responde":** falta correr ms-autenticacion (8082).
- **401 "se cerro por inactividad":** pasó el tiempo sin usarla. Manda `0. Login` otra vez.
