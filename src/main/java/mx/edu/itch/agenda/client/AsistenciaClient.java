package mx.edu.itch.agenda.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import mx.edu.itch.agenda.dto.AsistenciaDiasRequestDTO;

/**
 * Unico lugar donde se habla con ms-asistencia (Andrea), contrato seccion 9, "Aviso a ms-asistencia".
 *
 * Cuando se libera o se mueve una reserva, se le manda PATCH /api/v1/asistencias/evento/{eventoId}/dias
 * con los dias que el evento todavia tiene reservados, reenviando el header Authorization.
 * ms-asistencia se busca en Eureka por su nombre (asistencia.servicio).
 *
 * Nunca lanza error: si ms-asistencia no esta o falla, la liberacion ya quedo guardada y solo se avisa
 * con asistenciaActualizada=false (y queda en el log).
 */
@Component
public class AsistenciaClient {

    private static final Logger log = LoggerFactory.getLogger(AsistenciaClient.class);

    private final ObjectProvider<DiscoveryClient> discovery;
    private final String servicio;
    private final boolean avisar;
    private final RestClient restClient;

    public AsistenciaClient(ObjectProvider<DiscoveryClient> discovery,
            @Value("${asistencia.servicio:ms-asistencia}") String servicio,
            @Value("${asistencia.avisar:true}") boolean avisar) {
        this.discovery = discovery;
        this.servicio = servicio;
        this.avisar = avisar;
        // Tiempos limite cortos: quien libera (ms-eventos) no debe quedarse esperando a ms-asistencia
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(fabrica).build();
        if (!avisar) {
            log.warn("ASISTENCIA_AVISAR=false: no se le avisa a ms-asistencia al liberar o mover reservas");
        }
    }

    /**
     * Manda los dias vigentes del evento.
     * Devuelve true si ms-asistencia respondio 2xx, false si no esta en Eureka o fallo,
     * y null si el aviso esta apagado (ASISTENCIA_AVISAR=false), para que el campo no salga en el JSON.
     */
    public Boolean actualizarDias(Long eventoId, AsistenciaDiasRequestDTO dias, String authorization) {
        if (!avisar) {
            return null;
        }
        ServiceInstance destino = instancia();
        if (destino == null) {
            log.warn("Aviso a {} NO enviado (evento {}): no esta registrado en Eureka", servicio, eventoId);
            return false;
        }
        URI url = destino.getUri().resolve("/api/v1/asistencias/evento/" + eventoId + "/dias");
        try {
            restClient.patch()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(dias)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Aviso a {}: evento {} queda con dias vigentes {}", servicio, eventoId, dias.vigentes());
            return true;
        } catch (Exception e) {
            log.warn("Aviso a {} NO enviado (evento {}): {}", servicio, eventoId, e.getMessage());
            return false;
        }
    }

    private ServiceInstance instancia() {
        try {
            DiscoveryClient cliente = discovery.getIfAvailable();
            if (cliente == null) {
                return null;
            }
            List<ServiceInstance> instancias = cliente.getInstances(servicio);
            return instancias == null || instancias.isEmpty() ? null : instancias.get(0);
        } catch (RuntimeException e) {
            log.warn("No se pudo consultar Eureka para buscar {}: {}", servicio, e.getMessage());
            return null;
        }
    }
}
