package mx.edu.itch.agenda.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import mx.edu.itch.agenda.dto.EspacioRemotoDTO;
import mx.edu.itch.agenda.exception.ConflictoException;
import mx.edu.itch.agenda.exception.RecursoNoEncontradoException;
import mx.edu.itch.agenda.exception.ServicioNoDisponibleException;

/**
 * Unico lugar donde se consultan los espacios de Roberta. Antes de reservar se revisa que el espacio
 * exista, no este dado de baja (estatus 0) y no este en MANTENIMIENTO (contrato, seccion 9).
 *
 * Solo por Eureka: ms-espacios se busca en Eureka por su nombre (espacios.servicio) y se le llama por HTTP
 * reenviando el header Authorization (contrato, seccion 5). Ya no se lee su base de datos directo.
 * Si ms-espacios no esta registrado en Eureka, la reserva no se hace (503).
 */
@Component
public class EspaciosClient {

    private static final String NO_RESPONDE = "El servicio de espacios no respondio, intenta mas tarde";

    private final ObjectProvider<DiscoveryClient> discovery;
    private final String servicio;
    private final RestClient restClient;

    public EspaciosClient(ObjectProvider<DiscoveryClient> discovery,
            @Value("${espacios.servicio:ms-espacios}") String servicio) {
        this.discovery = discovery;
        this.servicio = servicio;

        // Tiempos limite: si ms-espacios esta dormido no nos quedamos esperando para siempre
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(30));
        this.restClient = RestClient.builder().requestFactory(fabrica).build();
    }

    /**
     * GET /api/v1/espacios/{id}. Lanza 404 si no existe o esta dado de baja,
     * 409 si esta en MANTENIMIENTO y 503 si ms-espacios no esta en Eureka o no responde.
     */
    public EspacioRemotoDTO validarParaReservar(Long espacioId, String authorization) {
        EspacioRemotoDTO espacio = leerDeApi(espacioId, authorization);

        if (espacio == null || Integer.valueOf(0).equals(espacio.getEstatus())) {
            throw new RecursoNoEncontradoException("El espacio " + espacioId + " esta dado de baja");
        }
        if ("MANTENIMIENTO".equalsIgnoreCase(espacio.getEstado())) {
            throw new ConflictoException("El espacio " + nombre(espacio) + " esta en MANTENIMIENTO y no se puede reservar");
        }
        return espacio;
    }

    /** Busca ms-espacios en Eureka; si no esta, 503. */
    private ServiceInstance instancia() {
        List<ServiceInstance> instancias;
        try {
            DiscoveryClient cliente = discovery.getIfAvailable();
            instancias = cliente == null ? List.of() : cliente.getInstances(servicio);
        } catch (RuntimeException e) {
            throw new ServicioNoDisponibleException("No se pudo consultar Eureka para buscar " + servicio, e);
        }
        if (instancias == null || instancias.isEmpty()) {
            throw new ServicioNoDisponibleException(
                    "El servicio de espacios (" + servicio + ") no esta conectado a Eureka, no se puede reservar");
        }
        return instancias.get(0);
    }

    /** GET /api/v1/espacios/{id} en ms-espacios (la direccion la da Eureka). */
    private EspacioRemotoDTO leerDeApi(Long espacioId, String authorization) {
        String base = instancia().getUri().toString();
        try {
            return restClient.get()
                    .uri(base + "/api/v1/espacios/{id}", espacioId)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(EspacioRemotoDTO.class);
        } catch (RestClientResponseException e) {
            throw traducirError(e, espacioId);
        } catch (RestClientException e) {
            throw new ServicioNoDisponibleException(NO_RESPONDE, e);
        }
    }

    private static String nombre(EspacioRemotoDTO espacio) {
        return espacio.getNombre() != null ? espacio.getNombre() : String.valueOf(espacio.getId());
    }

    /** Convierte la respuesta de error de ms-espacios en nuestras excepciones, conservando su mensaje. */
    @SuppressWarnings("unchecked")
    private RuntimeException traducirError(RestClientResponseException e, Long espacioId) {
        if (e.getStatusCode().value() == 404) {
            String mensaje = null;
            try {
                Map<String, Object> cuerpo = e.getResponseBodyAs(Map.class);
                mensaje = cuerpo == null ? null : (String) cuerpo.get("message");
            } catch (RuntimeException ignorada) {
                // El cuerpo no era el JSON de error del contrato; se usa un mensaje generico
            }
            return new RecursoNoEncontradoException(mensaje != null ? mensaje : "No existe el espacio " + espacioId);
        }
        // 401/403 aqui significan que el token no sirvio en ms-espacios (otra JWT_SECRET); 5xx que ms-espacios fallo
        return new ServicioNoDisponibleException(
                "El servicio de espacios respondio con error " + e.getStatusCode().value(), e);
    }
}
