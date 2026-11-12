package mx.edu.itch.agenda.exception;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;
import mx.edu.itch.agenda.dto.ErrorResponseDTO;

/**
 * Convierte cualquier excepcion en la respuesta de error del contrato (seccion 4).
 * Asi ms-eventos y el frontend siempre reciben la misma forma y solo tienen que leer "message".
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<ErrorResponseDTO> noEncontrado(RecursoNoEncontradoException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", ex.getMessage(), req, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponseDTO> rutaNoExiste(NoResourceFoundException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", "La ruta no existe", req, null);
    }

    @ExceptionHandler(ConflictoException.class)
    public ResponseEntity<ErrorResponseDTO> conflicto(ConflictoException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.CONFLICT, "CONFLICTO", ex.getMessage(), req, ex.getDetalles());
    }

    /**
     * Respaldo del bloqueo: si MySQL tuvo que cancelar una de dos reservas simultaneas del mismo
     * espacio (deadlock o espera agotada), se responde 409 para que se intente de nuevo.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponseDTO> bloqueo(PessimisticLockingFailureException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.CONFLICT, "CONFLICTO",
                "Otra reserva de ese espacio se estaba registrando al mismo tiempo, intenta de nuevo", req, null);
    }

    @ExceptionHandler(ValidacionException.class)
    public ResponseEntity<ErrorResponseDTO> reglaDeNegocio(ValidacionException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", ex.getMessage(), req, null);
    }

    /** Falla alguna anotacion del DTO (@NotNull, @Positive, ...). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponseDTO> camposInvalidos(MethodArgumentNotValidException ex, HttpServletRequest req) {
        List<String> detalles = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "Hay datos faltantes o con formato incorrecto", req, detalles);
    }

    /** JSON mal formado, o una fecha u hora con formato incorrecto (por ejemplo "horaInicio": "10am"). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponseDTO> jsonInvalido(HttpMessageNotReadableException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION",
                "El cuerpo de la peticion no es valido (fecha AAAA-MM-DD, horas HH:mm)", req, null);
    }

    /** Un parametro de la URL con tipo incorrecto, por ejemplo /reservas/abc o ?fecha=hoy. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponseDTO> parametroInvalido(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION",
                "El parametro '" + ex.getName() + "' tiene un valor invalido", req, null);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponseDTO> parametroFaltante(MissingServletRequestParameterException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION",
                "Falta el parametro '" + ex.getParameterName() + "'", req, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponseDTO> metodoNoPermitido(HttpRequestMethodNotSupportedException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.METHOD_NOT_ALLOWED, "VALIDACION",
                "El metodo " + ex.getMethod() + " no esta permitido en esta ruta", req, null);
    }

    @ExceptionHandler({ SinPermisoException.class, AccessDeniedException.class })
    public ResponseEntity<ErrorResponseDTO> sinPermiso(RuntimeException ex, HttpServletRequest req) {
        String mensaje = ex instanceof SinPermisoException ? ex.getMessage() : "No tienes permiso para esta accion";
        return respuesta(HttpStatus.FORBIDDEN, "SIN_PERMISO", mensaje, req, null);
    }

    @ExceptionHandler(ServicioNoDisponibleException.class)
    public ResponseEntity<ErrorResponseDTO> servicioCaido(ServicioNoDisponibleException ex, HttpServletRequest req) {
        log.warn("Fallo la llamada a otro microservicio: {}", ex.getMessage(), ex.getCause());
        return respuesta(HttpStatus.SERVICE_UNAVAILABLE, "SERVICIO_NO_DISPONIBLE", ex.getMessage(), req, null);
    }

    /** Cualquier otro error: se registra en el log, pero al cliente nunca se le manda el stack trace. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDTO> errorInterno(Exception ex, HttpServletRequest req) {
        log.error("Error no controlado en {}", req.getRequestURI(), ex);
        return respuesta(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Ocurrio un error interno", req, null);
    }

    private ResponseEntity<ErrorResponseDTO> respuesta(HttpStatus status, String error, String mensaje,
            HttpServletRequest req, List<String> detalles) {
        ErrorResponseDTO cuerpo = new ErrorResponseDTO(status.value(), error, mensaje, req.getRequestURI(), detalles);
        return ResponseEntity.status(status).body(cuerpo);
    }
}
