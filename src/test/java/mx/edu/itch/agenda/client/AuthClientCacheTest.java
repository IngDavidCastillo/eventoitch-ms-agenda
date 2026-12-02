package mx.edu.itch.agenda.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/** La sesion valida se recuerda unos segundos; la rechazada se vuelve a preguntar siempre. */
class AuthClientCacheTest {

    private HttpServer servidor;
    private final AtomicInteger llamadas = new AtomicInteger();
    private volatile int respuesta = 200;

    @BeforeEach
    void levantar() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/api/v1/auth/validar", ex -> {
            llamadas.incrementAndGet();
            byte[] cuerpo = respuesta == 200 ? new byte[0] : "{\"message\":\"Sesion cerrada\"}".getBytes();
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(respuesta, cuerpo.length == 0 ? -1 : cuerpo.length);
            if (cuerpo.length > 0) {
                ex.getResponseBody().write(cuerpo);
            }
            ex.close();
        });
        servidor.start();
    }

    @AfterEach
    void bajar() {
        servidor.stop(0);
    }

    private String url() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort();
    }

    @Test
    void sesionActivaSeRecuerda() {
        AuthClient cliente = new AuthClient(url(), 30);
        for (int i = 0; i < 5; i++) {
            assertThat(cliente.revisarSesion("Bearer a")).isNull();
        }
        assertThat(llamadas.get()).isEqualTo(1);
        assertThat(cliente.revisarSesion("Bearer b")).isNull();
        assertThat(llamadas.get()).isEqualTo(2);
    }

    @Test
    void sesionRechazadaSiempreSePregunta() {
        respuesta = 401;
        AuthClient cliente = new AuthClient(url(), 30);
        assertThat(cliente.revisarSesion("Bearer x")).isEqualTo("Sesion cerrada");
        assertThat(cliente.revisarSesion("Bearer x")).isEqualTo("Sesion cerrada");
        assertThat(llamadas.get()).isEqualTo(2);
    }

    @Test
    void conCeroSegundosNoRecuerda() {
        AuthClient cliente = new AuthClient(url(), 0);
        cliente.revisarSesion("Bearer a");
        cliente.revisarSesion("Bearer a");
        assertThat(llamadas.get()).isEqualTo(2);
    }
}
