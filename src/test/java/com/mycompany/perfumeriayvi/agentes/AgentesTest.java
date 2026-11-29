package com.mycompany.perfumeriayvi.agentes;

import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;
import com.mycompany.perfumeriayvi.model.entity.Producto;
import com.mycompany.perfumeriayvi.model.repository.ProductoRepository;
import com.mycompany.perfumeriayvi.model.service.InventarioCambiadoEvento;
import com.mycompany.perfumeriayvi.model.service.OrdenCompraService;
import com.mycompany.perfumeriayvi.model.service.ReglaNegocioException;
import com.mycompany.perfumeriayvi.monitoreo.MetricasAgentes;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Pruebas de los dos agentes, de su interacción por mensajes, de su memoria en la base de datos,
 * de la orden de compra y de la llamada al microservicio ms-inventario.
 * El "publicador" de la prueba reparte cada mensaje a los dos agentes, igual que hace Spring.
 */
class AgentesTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-24T17:00:00Z"), ZoneId.of("America/Bogota"));

    private ProductoRepository productos;
    private HistorialVentasRepository historial;
    private AgentesRepository memoria;
    private ClienteMsInventario ms;
    private OrdenCompraService ordenes;
    private SimpleMeterRegistry registro;
    private CanalAgentes canal;
    private AgenteReactivoStock reactivo;
    private AgenteDeliberativoCompras deliberativo;
    private final List<Producto> inventario = new ArrayList<>();

    @BeforeEach
    void preparar() {
        productos = mock(ProductoRepository.class);
        historial = mock(HistorialVentasRepository.class);
        memoria = mock(AgentesRepository.class);
        ms = mock(ClienteMsInventario.class);
        ordenes = mock(OrdenCompraService.class);
        registro = new SimpleMeterRegistry();
        MetricasAgentes metricas = new MetricasAgentes(registro);
        List<Object> destinos = new ArrayList<>();
        ApplicationEventPublisher publicador = evento -> {
            if (evento instanceof MensajeAgente m) {
                for (Object agente : destinos) {
                    if (agente instanceof AgenteReactivoStock r) r.recibir(m);
                    if (agente instanceof AgenteDeliberativoCompras d) d.recibir(m);
                }
            }
        };
        canal = new CanalAgentes(publicador, RELOJ, memoria, metricas);
        reactivo = new AgenteReactivoStock(productos, canal, RELOJ, memoria, historial, ms, metricas, 7);
        deliberativo = new AgenteDeliberativoCompras(productos, historial, canal, RELOJ, ordenes, metricas,
                1_000_000, 7, 1.65);
        destinos.add(reactivo);
        destinos.add(deliberativo);

        // Producto 1: se vende ~60 und/mes y casi no tiene stock; producto 2: se vende poco y tiene mucho
        inventario.add(producto(1, "Aqua Brisa 100 ml", "Réplica Triple A", 3, 28000));
        inventario.add(producto(2, "Ámbar Real 75 ml", "Original", 40, 250000));
        inventario.add(producto(3, "Coco Tropical 60 ml", "Preparado", 0, 15000));
        when(productos.listar()).thenReturn(inventario);
        for (Producto p : inventario) {
            when(productos.buscarPorId(p.getId())).thenReturn(Optional.of(p));
        }
        List<VentaMensual> ventas = new ArrayList<>();
        for (int t = 0; t < 34; t++) {
            YearMonth mes = YearMonth.of(2024, 1).plusMonths(t);
            ventas.add(new VentaMensual(1, mes, 50 + t / 2));
            ventas.add(new VentaMensual(2, mes, 2));
            ventas.add(new VentaMensual(3, mes, 30));
        }
        when(historial.ventasMensuales()).thenReturn(ventas);
        when(historial.ventasDiariasRecientes(anyInt(), anyInt())).thenReturn(2.0);
    }

    private static Producto producto(int id, String nombre, String categoria, int stock, double precioCompra) {
        return new Producto(id, nombre, "YVI", "Perfume", categoria, "-", precioCompra, precioCompra * 1.6, stock, 5, 1);
    }

    private long contar(TipoMensaje tipo) {
        return canal.historial().stream().filter(m -> m.tipo() == tipo).count();
    }

    // ------------------------------------------------------------------ agente reactivo

    @Test
    void reactivoAplicaSusReglasAlPercibirUnaVenta() {
        reactivo.percibirCambioInventario(new InventarioCambiadoEvento(List.of(1, 2, 3), "venta registrada"));

        List<AlertaStock> alertas = reactivo.alertasActivas();
        assertEquals(2, alertas.size());
        assertEquals(AlertaStock.Nivel.AGOTADO, alertas.get(0).getNivel());   // R1: Coco Tropical en 0
        assertEquals(3, alertas.get(0).getIdProducto());
        assertEquals(AlertaStock.Nivel.STOCK_BAJO, alertas.get(1).getNivel()); // R2: Aqua Brisa 3 ≤ 5
        assertEquals(3, reactivo.getPercepciones());
        assertEquals(1.0, registro.get("perfumeria.agentes.alertas").tag("nivel", "AGOTADO").gauge().value());
    }

    @Test
    void reactivoNoRepiteLaSolicitudYRetiraLaAlertaCuandoHayStock() {
        reactivo.revisarInventario();
        long solicitudes = contar(TipoMensaje.SOLICITUD_COMPRA);
        reactivo.revisarInventario();
        assertEquals(solicitudes, contar(TipoMensaje.SOLICITUD_COMPRA), "no debe insistir con la misma alerta");

        inventario.get(0).setStock(500); // llegó el pedido de Aqua Brisa
        reactivo.revisarInventario();     // R3
        assertTrue(reactivo.alertasActivas().stream().noneMatch(a -> a.getIdProducto() == 1));
        verify(memoria).eliminarAlerta(1);
    }

    // ------------------------------------------------------------------ memoria en la base de datos

    @Test
    void lasAlertasLosPuntosYLosMensajesSeGuardanEnLaBaseDeDatos() {
        reactivo.revisarInventario();

        verify(memoria, atLeast(2)).guardarAlerta(any(AlertaStock.class));
        verify(memoria, atLeastOnce()).guardarPuntosReorden(anyMap());
        verify(memoria, times(canal.historial().size())).guardarMensaje(any(MensajeAgente.class));
    }

    @Test
    void alArrancarRecuperaLoQueTeniaGuardado() {
        AlertaStock guardada = AlertaStock.restaurar(1, "Aqua Brisa 100 ml", AlertaStock.Nivel.STOCK_BAJO, 3, 80,
                "R2", LocalDateTime.now(RELOJ), 120, "Recomiendo pedir 120", null);
        when(memoria.alertas()).thenReturn(List.of(guardada));
        when(memoria.puntosReorden()).thenReturn(Map.of(1, 80));
        MensajeAgente viejo = new MensajeAgente(41, LocalDateTime.now(RELOJ), "a", "b", TipoMensaje.PLAN_GENERADO,
                0, null, 0, "plan", null);
        when(memoria.ultimosMensajes(anyInt())).thenReturn(List.of(viejo));
        when(memoria.ultimoIdMensaje()).thenReturn(41L);

        reactivo.recuperarMemoria();
        canal.recuperarHistorial();

        assertEquals(1, reactivo.alertasActivas().size());
        assertEquals(80, reactivo.puntoReorden(inventario.get(0)));
        assertEquals(viejo, canal.historial().get(0));
        assertEquals(42, canal.enviar("a", "b", TipoMensaje.PLAN_GENERADO, 0, null, 0, "nuevo", null).id());
    }

    @Test
    void siLaBaseDeDatosFallaLosAgentesSiguenTrabajando() {
        doThrow(new RuntimeException("BD caída")).when(memoria).guardarAlerta(any());
        doThrow(new RuntimeException("BD caída")).when(memoria).guardarMensaje(any());
        assertEquals(2, reactivo.revisarInventario());
    }

    // ------------------------------------------------------------------ interacción entre agentes

    @Test
    void elDeliberativoContestaLaSolicitudYAjustaLasReglasDelReactivo() {
        reactivo.revisarInventario();

        AlertaStock aqua = reactivo.alertasActivas().stream().filter(a -> a.getIdProducto() == 1).findFirst().orElseThrow();
        assertNotNull(aqua.getCantidadSugerida(), "el deliberativo debe contestar cuánto pedir");
        assertTrue(aqua.getCantidadSugerida() > 50);
        assertTrue(aqua.getRespuesta().contains("Recomiendo pedir"));
        assertTrue(reactivo.puntosReorden().get(1) > 5);
        assertTrue(contar(TipoMensaje.RESPUESTA_COMPRA) >= 2);
    }

    // ------------------------------------------------------------------ microservicio ms-inventario

    @Test
    void elReactivoLePideElCalculoAlMicroservicio() {
        when(ms.isHabilitado()).thenReturn(true);
        when(ms.consultar(any())).thenReturn(CompletableFuture.completedFuture(Optional.of(
                new ClienteMsInventario.Respuesta(1, "Aqua Brisa 100 ml", "CRITICO", true, 19, 79, 1.5, "Pida 79 unidades hoy."))));

        reactivo.revisarInventario();

        ArgumentCaptor<ClienteMsInventario.Solicitud> solicitud = ArgumentCaptor.forClass(ClienteMsInventario.Solicitud.class);
        verify(ms, times(2)).consultar(solicitud.capture());
        assertEquals(2.0, solicitud.getAllValues().get(0).ventasDiarias());
        assertEquals(7, solicitud.getAllValues().get(0).diasEntregaProveedor());
        assertTrue(reactivo.alertasActivas().get(0).getRespuestaMicroservicio().contains("Pida 79"));
        assertEquals(2, contar(TipoMensaje.SOLICITUD_MICROSERVICIO));
        assertEquals(2, contar(TipoMensaje.RESPUESTA_MICROSERVICIO));
        assertEquals(2.0, registro.get("perfumeria.agentes.microservicio").tag("resultado", "ok").counter().count());
    }

    @Test
    void siElMicroservicioNoRespondeAvisaUnaSolaVez() {
        when(ms.isHabilitado()).thenReturn(true);
        when(ms.getUrl()).thenReturn("http://localhost:8091");
        when(ms.consultar(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        reactivo.revisarInventario(); // 2 alertas, 2 llamadas fallidas

        assertEquals(1, contar(TipoMensaje.RESPUESTA_MICROSERVICIO), "no debe llenar la conversación de avisos");
        assertTrue(reactivo.alertasActivas().get(0).getRespuestaMicroservicio().contains("no respondió"));
        assertEquals(2.0, registro.get("perfumeria.agentes.microservicio").tag("resultado", "error").counter().count());
    }

    // ------------------------------------------------------------------ agente deliberativo

    @Test
    void deliberativoPrioridadYPresupuesto() {
        reactivo.revisarInventario(); // le reporta Aqua Brisa y Coco Tropical
        PlanCompras plan = deliberativo.planificar(1_500_000);

        assertEquals("2026-11", plan.mes());
        assertEquals(34, plan.mesesHistoria());
        assertTrue(plan.costoNecesario() > plan.presupuesto(), "el presupuesto no alcanza para todo");
        assertTrue(plan.costoPlan() <= plan.presupuesto());
        LineaPlan primero = plan.lineas().get(0);
        assertTrue(primero.urgente(), "primero lo que reportó el agente reactivo");
        assertEquals(1, primero.prioridad());
        LineaPlan ambar = plan.lineas().stream().filter(l -> l.idProducto() == 2).findFirst().orElseThrow();
        assertEquals(AgenteDeliberativoCompras.NO_COMPRAR, ambar.decision());
        assertTrue(plan.lineas().stream().anyMatch(l -> !l.decision().equals(AgenteDeliberativoCompras.COMPRAR)
                && l.necesidad() > 0), "algo queda parcial o aplazado por presupuesto");
        assertEquals(6, plan.razonamiento().size());
        assertSame(plan, deliberativo.getUltimoPlan());
        assertEquals(plan.costoPlan(), registro.get("perfumeria.agentes.plan.costo").gauge().value(), 1);
    }

    @Test
    void conPresupuestoSuficienteCompraTodoLoNecesario() {
        PlanCompras plan = deliberativo.planificar(150_000_000);
        assertEquals(plan.costoNecesario(), plan.costoPlan(), 0.001);
        assertEquals(0, plan.productosAplazados() + plan.productosParciales());
        assertEquals(3, reactivo.puntosReorden().size());
    }

    @Test
    void lasUnidadesEnCaminoSeDescuentanDeLoQueHayQueComprar() {
        when(ordenes.unidadesEnCamino()).thenReturn(Map.of(1, 500));
        PlanCompras plan = deliberativo.planificar(150_000_000);

        LineaPlan aqua = plan.lineas().stream().filter(l -> l.idProducto() == 1).findFirst().orElseThrow();
        assertEquals(500, aqua.enCamino());
        assertEquals(0, aqua.necesidad());
        assertTrue(aqua.justificacion().contains("en camino 500"));
    }

    @Test
    void presupuestoInvalido() {
        assertThrows(ReglaNegocioException.class, () -> deliberativo.planificar(0));
        assertThrows(ReglaNegocioException.class, () -> deliberativo.planificar(-5));
    }

    // ------------------------------------------------------------------ cerrar el ciclo: orden de compra

    @Test
    void aprobarElPlanCreaLaOrdenDeCompraUnaSolaVez() {
        assertThrows(ReglaNegocioException.class, () -> deliberativo.aprobarUltimoPlan("admin"), "sin plan no hay qué aprobar");
        PlanCompras plan = deliberativo.planificar(150_000_000);
        when(ordenes.crear(any(), eq("admin"))).thenAnswer(inv -> {
            OrdenCompra o = inv.getArgument(0);
            o.setUnidades(o.getDetalles().stream().mapToInt(d -> d.getCantidad()).sum());
            return 7;
        });

        assertEquals(7, deliberativo.aprobarUltimoPlan("admin"));

        ArgumentCaptor<OrdenCompra> orden = ArgumentCaptor.forClass(OrdenCompra.class);
        verify(ordenes).crear(orden.capture(), eq("admin"));
        assertEquals("2026-11", orden.getValue().getMes());
        assertEquals(plan.unidadesPlan(), orden.getValue().getUnidades());
        assertEquals(7, deliberativo.getOrdenDelUltimoPlan());
        assertEquals(1, contar(TipoMensaje.ORDEN_COMPRA));
        assertThrows(ReglaNegocioException.class, () -> deliberativo.aprobarUltimoPlan("admin"), "no se aprueba dos veces");
    }

    @Test
    void mensajeGuardaSusDatos() {
        MensajeAgente m = canal.enviar("a", "b", TipoMensaje.PLAN_GENERADO, 0, null, 0, "hola", Map.of(1, 2));
        assertEquals(1, m.id());
        assertEquals(Map.of(1, 2), m.datos());
        assertEquals(m, canal.historial().get(0));
        assertEquals(1.0, registro.get("perfumeria.agentes.mensajes").tag("tipo", "PLAN_GENERADO").counter().count());
    }

    @Test
    void losDatosDelMensajeSeGuardanComoTexto() {
        assertEquals(Map.of(1, 83, 2, 50), JdbcAgentesRepository.decodificar(JdbcAgentesRepository.codificar(Map.of(1, 83, 2, 50))));
        assertNull(JdbcAgentesRepository.codificar(Map.of()));
        assertTrue(JdbcAgentesRepository.decodificar(null).isEmpty());
    }
}
