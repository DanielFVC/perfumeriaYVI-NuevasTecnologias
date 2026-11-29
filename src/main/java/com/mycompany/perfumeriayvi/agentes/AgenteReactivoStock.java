package com.mycompany.perfumeriayvi.agentes;

import com.mycompany.perfumeriayvi.model.entity.Producto;
import com.mycompany.perfumeriayvi.model.repository.ProductoRepository;
import com.mycompany.perfumeriayvi.model.service.InventarioCambiadoEvento;
import com.mycompany.perfumeriayvi.monitoreo.MetricasAgentes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AGENTE REACTIVO de stock (agente reactivo simple, de reflejo).
 *
 * <ul>
 *   <li><b>Percibe</b>: cada cambio de inventario ({@link InventarioCambiadoEvento}: ventas y órdenes de
 *       compra recibidas) y, además, revisa todo el inventario cada cierto tiempo.</li>
 *   <li><b>Decide</b> con reglas fijas condición → acción, sin planear ni pronosticar:
 *     <ol>
 *       <li>R1: si stock = 0 → alerta AGOTADO y solicitud urgente de compra.</li>
 *       <li>R2: si stock ≤ punto de reorden → alerta STOCK BAJO y solicitud de compra.</li>
 *       <li>R3: si stock &gt; punto de reorden → se retira la alerta del producto.</li>
 *     </ol></li>
 *   <li><b>Actúa</b>: levanta la alerta, le envía una {@link TipoMensaje#SOLICITUD_COMPRA} al agente
 *       deliberativo y le pide el cálculo de reabastecimiento al microservicio ms-inventario.</li>
 * </ul>
 * No tiene un modelo del mundo: el único parámetro de sus reglas, el punto de reorden, empieza en el
 * stock mínimo del producto y lo actualiza el agente deliberativo. Sus alertas y puntos de reorden
 * se guardan en la base de datos (tablas agente_alerta y agente_punto_reorden).
 */
@Component
public class AgenteReactivoStock {

    private static final Logger LOG = LoggerFactory.getLogger(AgenteReactivoStock.class);
    private static final Duration AVISO_MS_CAIDO = Duration.ofMinutes(5);

    private final ProductoRepository productos;
    private final CanalAgentes canal;
    private final Clock reloj;
    private final AgentesRepository memoria;
    private final HistorialVentasRepository historial;
    private final ClienteMsInventario msInventario;
    private final MetricasAgentes metricas;
    private final int diasEntrega;

    private final Map<Integer, Integer> puntosReorden = new ConcurrentHashMap<>();
    private final Map<Integer, AlertaStock> alertas = new ConcurrentHashMap<>();
    private final AtomicInteger percepciones = new AtomicInteger();
    private volatile LocalDateTime ultimaRevision;
    private volatile LocalDateTime ultimoAvisoMsCaido;

    public AgenteReactivoStock(ProductoRepository productos, CanalAgentes canal, Clock reloj,
                               AgentesRepository memoria, HistorialVentasRepository historial,
                               ClienteMsInventario msInventario, MetricasAgentes metricas,
                               @Value("${agentes.deliberativo.dias-entrega:7}") int diasEntrega) {
        this.productos = productos;
        this.canal = canal;
        this.reloj = reloj;
        this.memoria = memoria;
        this.historial = historial;
        this.msInventario = msInventario;
        this.metricas = metricas;
        this.diasEntrega = diasEntrega;
    }

    /** Al arrancar recupera sus alertas y los puntos de reorden guardados. */
    @EventListener(ApplicationReadyEvent.class)
    public void recuperarMemoria() {
        try {
            puntosReorden.putAll(memoria.puntosReorden());
            memoria.alertas().forEach(a -> alertas.put(a.getIdProducto(), a));
            actualizarMetricas();
            LOG.info("Agente reactivo: {} alertas y {} puntos de reorden recuperados", alertas.size(), puntosReorden.size());
        } catch (RuntimeException e) {
            LOG.warn("El agente reactivo no pudo recuperar su memoria: {}", e.getMessage());
        }
    }

    // ------------------------------------------------------------------ SENSORES

    /** Sensor 1: se activa solo después de que la venta o la recepción queda guardada en la base de datos. */
    @TransactionalEventListener(fallbackExecution = true)
    public void percibirCambioInventario(InventarioCambiadoEvento evento) {
        for (Integer id : evento.idsProductos()) {
            productos.buscarPorId(id).ifPresent(this::reaccionar);
        }
    }

    /** Sensor 2: revisa todo el inventario periódicamente (por defecto cada 10 minutos). */
    @Scheduled(initialDelayString = "${agentes.reactivo.espera-inicial-ms:60000}",
               fixedDelayString = "${agentes.reactivo.intervalo-ms:600000}")
    public void revisarInventarioProgramado() {
        try {
            revisarInventario();
        } catch (RuntimeException e) {
            LOG.warn("El agente reactivo no pudo revisar el inventario: {}", e.getMessage());
        }
    }

    /** Revisa todos los productos y devuelve cuántas alertas quedaron activas. */
    public int revisarInventario() {
        productos.listar().forEach(this::reaccionar);
        ultimaRevision = LocalDateTime.now(reloj);
        return alertas.size();
    }

    // ------------------------------------------------------------------ REGLAS (condición → acción)

    /** Aplica las reglas R1, R2 y R3 a lo que percibe de un producto. */
    void reaccionar(Producto p) {
        percepciones.incrementAndGet();
        int punto = puntoReorden(p);
        if (p.getStock() == 0) {
            alertar(p, AlertaStock.Nivel.AGOTADO, punto, "R1: stock = 0, el producto está agotado");
        } else if (p.getStock() <= punto) {
            alertar(p, AlertaStock.Nivel.STOCK_BAJO, punto,
                    "R2: stock " + p.getStock() + " ≤ punto de reorden " + punto);
        } else if (alertas.remove(p.getId()) != null) { // R3: el stock se recuperó
            guardar(() -> memoria.eliminarAlerta(p.getId()));
            actualizarMetricas();
        }
    }

    private void alertar(Producto p, AlertaStock.Nivel nivel, int punto, String regla) {
        AlertaStock actual = alertas.get(p.getId());
        if (actual != null && actual.getNivel() == nivel) {
            return; // ya avisó por este producto en este nivel: no repite la solicitud
        }
        AlertaStock alerta = new AlertaStock(p.getId(), p.getNombre(), nivel, p.getStock(), punto, regla,
                LocalDateTime.now(reloj));
        alertas.put(p.getId(), alerta);
        guardar(() -> memoria.guardarAlerta(alerta));
        actualizarMetricas();
        String urgencia = nivel == AlertaStock.Nivel.AGOTADO ? "URGENTE: " : "";
        canal.enviar(CanalAgentes.REACTIVO, CanalAgentes.DELIBERATIVO, TipoMensaje.SOLICITUD_COMPRA,
                p.getId(), p.getNombre(), p.getStock(),
                urgencia + "se disparó la regla " + regla + ". ¿Cuántas unidades pido?", null);
        consultarMicroservicio(p, alerta);
    }

    /** Actuador 2: le pide al microservicio ms-inventario su cálculo de reabastecimiento. */
    private void consultarMicroservicio(Producto p, AlertaStock alerta) {
        if (!msInventario.isHabilitado()) {
            return;
        }
        double ventasDiarias = Math.round(historial.ventasDiariasRecientes(p.getId(), 30) * 100) / 100.0;
        ClienteMsInventario.Solicitud solicitud = new ClienteMsInventario.Solicitud(p.getId(), p.getNombre(),
                Math.min(p.getStock(), 100_000), Math.min(p.getStockMinimo(), 100_000),
                Math.min(ventasDiarias, 10_000), Math.max(1, Math.min(diasEntrega, 60)), 30);
        canal.enviar(CanalAgentes.REACTIVO, CanalAgentes.MS_INVENTARIO, TipoMensaje.SOLICITUD_MICROSERVICIO,
                p.getId(), p.getNombre(), p.getStock(), String.format(Locale.forLanguageTag("es-CO"),
                        "POST /api/v1/reabastecimiento: stock %d, mínimo %d, %.2f ventas diarias, %d días de entrega.",
                        solicitud.stockActual(), solicitud.stockMinimo(), solicitud.ventasDiarias(),
                        solicitud.diasEntregaProveedor()), null);
        msInventario.consultar(solicitud).thenAccept(respuesta -> recibirDelMicroservicio(p, alerta, respuesta));
    }

    private void recibirDelMicroservicio(Producto p, AlertaStock alerta, Optional<ClienteMsInventario.Respuesta> respuesta) {
        metricas.llamadaMicroservicio(respuesta.isPresent());
        if (respuesta.isPresent()) {
            ClienteMsInventario.Respuesta r = respuesta.get();
            String texto = "Nivel " + r.nivel() + ": " + r.mensaje();
            alerta.responderMicroservicio(texto);
            guardar(() -> memoria.guardarAlerta(alerta));
            canal.enviar(CanalAgentes.MS_INVENTARIO, CanalAgentes.REACTIVO, TipoMensaje.RESPUESTA_MICROSERVICIO,
                    p.getId(), p.getNombre(), r.cantidadSugerida(), texto, null);
            return;
        }
        alerta.responderMicroservicio("ms-inventario no respondió (¿está encendido?).");
        guardar(() -> memoria.guardarAlerta(alerta));
        LocalDateTime ahora = LocalDateTime.now(reloj);
        if (ultimoAvisoMsCaido == null || ultimoAvisoMsCaido.plus(AVISO_MS_CAIDO).isBefore(ahora)) {
            ultimoAvisoMsCaido = ahora;
            canal.enviar(CanalAgentes.MS_INVENTARIO, CanalAgentes.REACTIVO, TipoMensaje.RESPUESTA_MICROSERVICIO,
                    p.getId(), p.getNombre(), 0, "El microservicio no respondió en " + msInventario.getUrl()
                            + ". El agente sigue trabajando y usa la respuesta del agente deliberativo.", null);
        }
    }

    // ------------------------------------------------------------------ MENSAJES DEL OTRO AGENTE

    /** Recibe lo que le contesta el agente deliberativo. */
    @EventListener
    public void recibir(MensajeAgente mensaje) {
        if (!CanalAgentes.REACTIVO.equals(mensaje.para())) {
            return;
        }
        switch (mensaje.tipo()) {
            case AJUSTE_PUNTOS_REORDEN -> {
                puntosReorden.putAll(mensaje.datos());
                guardar(() -> memoria.guardarPuntosReorden(mensaje.datos()));
            }
            case RESPUESTA_COMPRA -> {
                AlertaStock alerta = alertas.get(mensaje.idProducto());
                if (alerta != null) {
                    alerta.responder(mensaje.cantidad(), mensaje.contenido());
                    guardar(() -> memoria.guardarAlerta(alerta));
                }
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ APOYO

    private void guardar(Runnable accion) {
        try {
            accion.run();
        } catch (RuntimeException e) {
            LOG.warn("El agente reactivo no pudo guardar en la base de datos: {}", e.getMessage());
        }
    }

    private void actualizarMetricas() {
        int agotados = (int) alertas.values().stream().filter(AlertaStock::isAgotado).count();
        metricas.alertasActivas(agotados, alertas.size() - agotados);
    }

    public int puntoReorden(Producto p) {
        return puntosReorden.getOrDefault(p.getId(), p.getStockMinimo());
    }

    public List<AlertaStock> alertasActivas() {
        List<AlertaStock> lista = new ArrayList<>(alertas.values());
        lista.sort(Comparator.comparing(AlertaStock::isAgotado).reversed()
                .thenComparing(AlertaStock::getStock));
        return lista;
    }

    public Map<Integer, Integer> puntosReorden() {
        return new TreeMap<>(puntosReorden);
    }

    public int getPercepciones() { return percepciones.get(); }
    public LocalDateTime getUltimaRevision() { return ultimaRevision; }
    public boolean isMicroservicioHabilitado() { return msInventario.isHabilitado(); }
    public String getUrlMicroservicio() { return msInventario.getUrl(); }

    public List<String> reglas() {
        return List.of("R1: si stock = 0 → alerta AGOTADO y solicitud urgente al agente deliberativo",
                "R2: si stock ≤ punto de reorden → alerta STOCK BAJO y solicitud de compra",
                "R3: si stock > punto de reorden → se retira la alerta");
    }
}
