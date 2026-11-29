package com.mycompany.perfumeriayvi.model.service;

import com.mycompany.perfumeriayvi.model.entity.DetalleVenta;
import com.mycompany.perfumeriayvi.model.entity.Venta;
import com.mycompany.perfumeriayvi.model.repository.VentaRepository;
import com.mycompany.perfumeriayvi.monitoreo.MetricasPerfumeria;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Pruebas de RF07 (CU07) y RF08 (CU08): cálculo de la venta y control de stock. */
class VentaServiceTest {

    private VentaRepository repositorio;
    private VentaService servicio;
    private SimpleMeterRegistry metricas;
    private ApplicationEventPublisher eventos;

    @BeforeEach
    void preparar() {
        repositorio = mock(VentaRepository.class);
        metricas = new SimpleMeterRegistry();
        eventos = mock(ApplicationEventPublisher.class);
        servicio = new VentaService(repositorio, new MetricasPerfumeria(metricas), eventos);
        when(repositorio.precioVenta(1)).thenReturn(OptionalDouble.of(35000));
        when(repositorio.precioVenta(2)).thenReturn(OptionalDouble.of(65000));
        when(repositorio.descontarStock(anyInt(), anyInt())).thenReturn(true);
        when(repositorio.registrar(any(), any())).thenReturn(99);
    }

    @Test
    void calculaTotalYAgrupaProductosRepetidos() {
        int id = servicio.registrar("2026-10-07", 4, List.of(1, 2, 1), List.of(1, 2, 2), 7, "vendedor");

        assertEquals(99, id);
        ArgumentCaptor<Venta> venta = ArgumentCaptor.forClass(Venta.class);
        verify(repositorio).registrar(venta.capture(), eq("vendedor"));
        assertEquals(2, venta.getValue().getDetalles().size());
        assertEquals(3 * 35000 + 2 * 65000, venta.getValue().getTotal(), 0.001);
        assertEquals(7, venta.getValue().getIdUser());
        verify(repositorio).descontarStock(1, 3);
        verify(repositorio).descontarStock(2, 2);
        // Monitoreo: la venta queda contada con su monto
        assertEquals(1.0, metricas.get("perfumeria.ventas").tag("operacion", "registrada").counter().count());
        assertEquals(3 * 35000 + 2 * 65000, metricas.get("perfumeria.ventas.monto").summary().totalAmount(), 0.001);
        // Agentes de IA: se avisa al agente reactivo qué productos cambiaron de stock
        verify(eventos).publishEvent(new InventarioCambiadoEvento(List.of(1, 2), "venta registrada"));
    }

    @Test
    void noRegistraSiNoHayStockSuficiente() {
        when(repositorio.descontarStock(2, 5)).thenReturn(false);
        when(repositorio.stockDisponible(2)).thenReturn(3);

        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> servicio.registrar("2026-10-07", 4, List.of(2), List.of(5), 7, "vendedor"));
        assertTrue(e.getMessage().contains("Stock insuficiente"));
        verify(repositorio, never()).registrar(any(), any());
        assertEquals(0.0, metricas.get("perfumeria.ventas").tag("operacion", "registrada").counter().count());
    }

    @Test
    void rechazaCantidadesNoPositivasYFechaInvalida() {
        assertThrows(ReglaNegocioException.class,
                () -> servicio.registrar("2026-10-07", 4, List.of(1), List.of(0), 7, "v"));
        assertThrows(ReglaNegocioException.class,
                () -> servicio.registrar("07/10/2026", 4, List.of(1), List.of(1), 7, "v"));
        assertThrows(ReglaNegocioException.class,
                () -> servicio.registrar("2026-10-07", 0, List.of(1), List.of(1), 7, "v"));
    }

    @Test
    void eliminarDevuelveElStock() {
        Venta v = new Venta();
        v.setId(10);
        v.setDetalles(List.of(new DetalleVenta(1, "A", 2, 70000), new DetalleVenta(2, "B", 1, 65000)));
        when(repositorio.buscarPorId(10)).thenReturn(Optional.of(v));

        servicio.eliminar(10, "admin");

        verify(repositorio).devolverStock(1, 2);
        verify(repositorio).devolverStock(2, 1);
        assertEquals(1.0, metricas.get("perfumeria.ventas").tag("operacion", "anulada").counter().count());
        verify(repositorio).eliminar(10, "admin");
    }

    @Test
    void actualizarDevuelveStockAnteriorYDescuentaElNuevo() {
        Venta anterior = new Venta();
        anterior.setId(10);
        anterior.setIdUser(3);
        anterior.setDetalles(List.of(new DetalleVenta(1, "A", 2, 70000)));
        when(repositorio.buscarPorId(10)).thenReturn(Optional.of(anterior));

        servicio.actualizar(10, "2026-10-08", 4, List.of(2), List.of(1), "admin");

        verify(repositorio).devolverStock(1, 2);
        verify(repositorio).descontarStock(2, 1);
        verify(repositorio).actualizar(argThat(v -> v.getId() == 10 && v.getIdUser() == 3), eq("admin"));
    }

    @Test
    void reportePorPaginasConElTotalDeTodasLasVentas() {
        when(repositorio.contar()).thenReturn(120);
        when(repositorio.totalVendido()).thenReturn(9_000_000.0);
        when(repositorio.listarPagina(50, 50)).thenReturn(List.of(new Venta()));

        PaginaVentas p = servicio.pagina(2, 50);

        assertEquals(2, p.pagina());
        assertEquals(3, p.totalPaginas());
        assertEquals(120, p.totalVentas());
        assertEquals(9_000_000.0, p.totalVendido(), 0.001);
        assertEquals(1, p.ventas().size());
        // Una página fuera de rango se ajusta a la última
        servicio.pagina(99, 50);
        verify(repositorio).listarPagina(50, 100);
    }
}
