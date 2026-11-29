package com.mycompany.perfumeriayvi.agentes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cliente HTTP del microservicio ms-inventario (POST /api/v1/reabastecimiento).
 *
 * El agente reactivo DECIDE que hay que reabastecer y el microservicio EJECUTA el cálculo de
 * reabastecimiento. La llamada se hace en segundo plano y con tiempo límite, así una venta nunca
 * espera al microservicio; si está apagado, el agente sigue funcionando y lo deja anotado.
 */
@Component
public class ClienteMsInventario {

    private static final Logger LOG = LoggerFactory.getLogger(ClienteMsInventario.class);

    /** Datos que espera el endpoint del microservicio (mismos nombres que SolicitudReabastecimiento). */
    public record Solicitud(int idProducto, String nombreProducto, int stockActual, int stockMinimo,
                            double ventasDiarias, int diasEntregaProveedor, int diasPlanificacion) {
    }

    /** Respuesta del microservicio (mismos nombres que RespuestaReabastecimiento). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Respuesta(Integer idProducto, String nombreProducto, String nivel, boolean necesitaPedido,
                            int puntoReorden, int cantidadSugerida, Double diasCobertura, String mensaje) {
    }

    private final RestClient cliente;
    private final boolean habilitado;
    private final String url;
    private final ExecutorService hilo = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "agente-ms-inventario");
        t.setDaemon(true);
        return t;
    });

    public ClienteMsInventario(@Value("${agentes.ms-inventario.url:http://localhost:8091}") String url,
                               @Value("${agentes.ms-inventario.habilitado:true}") boolean habilitado) {
        SimpleClientHttpRequestFactory tiempos = new SimpleClientHttpRequestFactory();
        tiempos.setConnectTimeout(2000);
        tiempos.setReadTimeout(3000);
        this.cliente = RestClient.builder().baseUrl(url).requestFactory(tiempos).build();
        this.habilitado = habilitado;
        this.url = url;
    }

    /** Envía la solicitud en segundo plano. Vacío si el microservicio está deshabilitado o no respondió. */
    public CompletableFuture<Optional<Respuesta>> consultar(Solicitud solicitud) {
        if (!habilitado) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                return Optional.ofNullable(cliente.post().uri("/api/v1/reabastecimiento")
                        .contentType(MediaType.APPLICATION_JSON).body(solicitud)
                        .retrieve().body(Respuesta.class));
            } catch (RuntimeException e) {
                LOG.warn("ms-inventario no respondió en {}: {}", url, e.getMessage());
                return Optional.empty();
            }
        }, hilo);
    }

    public boolean isHabilitado() { return habilitado; }
    public String getUrl() { return url; }

    @PreDestroy
    void cerrar() {
        hilo.shutdownNow();
    }
}
