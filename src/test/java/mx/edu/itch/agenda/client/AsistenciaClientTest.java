package mx.edu.itch.agenda.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;

import com.sun.net.httpserver.HttpServer;

import mx.edu.itch.agenda.dto.AsistenciaDiasRequestDTO;

/**
 * Prueba el AsistenciaClient contra un servidor HTTP falso (hace las veces de ms-asistencia):
 * que mande PATCH a la ruta acordada con Andrea, reenvie el token y el JSON salga {"vigentes":["AAAA-MM-DD"]}.
 */
class AsistenciaClientTest {

    HttpServer servidor;
    int codigoRespuesta = 200;
    final AtomicReference<String> metodo = new AtomicReference<>();
    final AtomicReference<String> ruta = new AtomicReference<>();
    final AtomicReference<String> token = new AtomicReference<>();
    final AtomicReference<String> cuerpo = new AtomicReference<>();
    DiscoveryClient discovery;
    ObjectProvider<DiscoveryClient> proveedor;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void arrancarAsistenciaFalsa() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/", intercambio -> {
            metodo.set(intercambio.getRequestMethod());
            ruta.set(intercambio.getRequestURI().getPath());
            token.set(intercambio.getRequestHeaders().getFirst("Authorization"));
            cuerpo.set(new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            intercambio.sendResponseHeaders(codigoRespuesta, -1);
            intercambio.close();
        });
        servidor.start();

        ServiceInstance instancia = mock(ServiceInstance.class);
        when(instancia.getUri()).thenReturn(URI.create("http://127.0.0.1:" + servidor.getAddress().getPort()));
        discovery = mock(DiscoveryClient.class);
        when(discovery.getInstances("ms-asistencia")).thenReturn(List.of(instancia));
        proveedor = mock(ObjectProvider.class);
        when(proveedor.getIfAvailable()).thenReturn(discovery);
    }

    @AfterEach
    void apagar() {
        servidor.stop(0);
    }

    @Test
    void mandaPatchConElTokenYLosDiasEnFormatoAcordado() {
        AsistenciaClient cliente = new AsistenciaClient(proveedor, "ms-asistencia", true);

        Boolean resultado = cliente.actualizarDias(4L,
                AsistenciaDiasRequestDTO.de(List.of(java.time.LocalDate.of(2026, 11, 12), java.time.LocalDate.of(2026, 11, 10))),
                "Bearer abc");

        assertThat(resultado).isTrue();
        assertThat(metodo.get()).isEqualTo("PATCH");
        assertThat(ruta.get()).isEqualTo("/api/v1/asistencias/evento/4/dias");
        assertThat(token.get()).isEqualTo("Bearer abc");
        assertThat(cuerpo.get()).isEqualTo("{\"vigentes\":[\"2026-11-10\",\"2026-11-12\"]}");
    }

    @Test
    void listaVaciaSiSeCanceloTodo() {
        AsistenciaClient cliente = new AsistenciaClient(proveedor, "ms-asistencia", true);

        assertThat(cliente.actualizarDias(4L, AsistenciaDiasRequestDTO.de(List.of()), "Bearer abc")).isTrue();
        assertThat(cuerpo.get()).isEqualTo("{\"vigentes\":[]}");
    }

    @Test
    void siAsistenciaRespondeErrorDevuelveFalseSinLanzarExcepcion() {
        codigoRespuesta = 500;
        AsistenciaClient cliente = new AsistenciaClient(proveedor, "ms-asistencia", true);

        assertThat(cliente.actualizarDias(4L, AsistenciaDiasRequestDTO.de(List.of()), "Bearer abc")).isFalse();
    }

    @Test
    void siNoEstaEnEurekaDevuelveFalse() {
        when(discovery.getInstances("ms-asistencia")).thenReturn(List.of());
        AsistenciaClient cliente = new AsistenciaClient(proveedor, "ms-asistencia", true);

        assertThat(cliente.actualizarDias(4L, AsistenciaDiasRequestDTO.de(List.of()), "Bearer abc")).isFalse();
        assertThat(metodo.get()).isNull();
    }

    @Test
    void conElAvisoApagadoNoLlamaYDevuelveNull() {
        AsistenciaClient cliente = new AsistenciaClient(proveedor, "ms-asistencia", false);

        assertThat(cliente.actualizarDias(4L, AsistenciaDiasRequestDTO.de(List.of()), "Bearer abc")).isNull();
        assertThat(metodo.get()).isNull();
    }
}
