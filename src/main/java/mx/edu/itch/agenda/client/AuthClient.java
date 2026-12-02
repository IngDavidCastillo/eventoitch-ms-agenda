package mx.edu.itch.agenda.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Pregunta a ms-autenticacion si la sesion del token sigue activa (GET /api/v1/auth/validar).
 * Asi ms-agenda rechaza un token de una sesion cerrada (logout) o cerrada por inactividad,
 * y cada uso del token en agenda cuenta como actividad (ms-autenticacion la renueva al validar).
 *
 * Para no hacer un viaje a ms-autenticacion en CADA peticion (la agenda puede pedir varias seguidas),
 * una respuesta "sesion activa" se recuerda unos segundos (auth.validar-cache-segundos, 30 por defecto).
 * Solo se recuerdan las sesiones activas: un token rechazado se vuelve a preguntar siempre.
 * Efecto: despues de un logout, agenda puede aceptar ese token a lo mucho esos segundos mas.
 */
@Component
public class AuthClient {

    private static final int MAX_CACHE = 2000;

    private final RestClient restClient;
    private final long cacheNanos;
    // token completo (header Authorization) -> momento (System.nanoTime) en que deja de valer
    private final Map<String, Long> sesionesActivas = new ConcurrentHashMap<>();

    public AuthClient(@Value("${auth.url}") String authUrl,
            @Value("${auth.validar-cache-segundos:30}") long cacheSegundos) {
        this.cacheNanos = Duration.ofSeconds(Math.max(0, cacheSegundos)).toNanos();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .baseUrl(authUrl)
                .requestFactory(fabrica)
                .build();
    }

    /**
     * @return null si la sesion esta activa; si no, el motivo que se manda en el 401
     */
    @SuppressWarnings("unchecked")
    public String revisarSesion(String authorization) {
        long ahora = System.nanoTime();
        Long vence = sesionesActivas.get(authorization);
        if (vence != null && vence - ahora > 0) {
            return null; // ya se valido hace poco
        }
        try {
            restClient.get()
                    .uri("/api/v1/auth/validar")
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .toBodilessEntity();
            recordar(authorization, ahora);
            return null;
        } catch (RestClientResponseException e) {
            sesionesActivas.remove(authorization);
            if (e.getStatusCode().value() == 401) {
                // Se reenvia el mensaje de ms-autenticacion (sesion cerrada, inactividad, etc.)
                try {
                    Map<String, Object> cuerpo = e.getResponseBodyAs(Map.class);
                    Object mensaje = cuerpo == null ? null : cuerpo.get("message");
                    if (mensaje != null) {
                        return mensaje.toString();
                    }
                } catch (RuntimeException ignorada) {
                    // El cuerpo no era el JSON de error del contrato
                }
                return "La sesion ya no es valida, inicia sesion de nuevo";
            }
            return "No se pudo validar la sesion: ms-autenticacion respondio con error " + e.getStatusCode().value();
        } catch (RestClientException e) {
            return "No se pudo validar la sesion: ms-autenticacion no responde";
        }
    }

    private void recordar(String authorization, long ahora) {
        if (cacheNanos == 0) {
            return;
        }
        if (sesionesActivas.size() >= MAX_CACHE) {
            sesionesActivas.entrySet().removeIf(e -> e.getValue() - ahora <= 0);
            if (sesionesActivas.size() >= MAX_CACHE) {
                sesionesActivas.clear();
            }
        }
        sesionesActivas.put(authorization, ahora + cacheNanos);
    }
}
