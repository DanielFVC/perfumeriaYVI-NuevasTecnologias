package com.mycompany.perfumeriayvi.model.service;

import com.mycompany.perfumeriayvi.model.entity.DetalleOrdenCompra;
import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;
import com.mycompany.perfumeriayvi.model.repository.OrdenCompraRepository;
import com.mycompany.perfumeriayvi.monitoreo.MetricasAgentes;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Pruebas de las órdenes de compra: aprobar el plan, recibir la mercancía y anular. */
class OrdenCompraServiceTest {

    private OrdenCompraRepository repositorio;
    private ApplicationEventPublisher eventos;
    private SimpleMeterRegistry registro;
    private OrdenCompraService servicio;

    @BeforeEach
    void preparar() {
        repositorio = mock(OrdenCompraRepository.class);
        eventos = mock(ApplicationEventPublisher.class);
        registro = new SimpleMeterRegistry();
        servicio = new OrdenCompraService(repositorio, eventos, new MetricasAgentes(registro));
    }

    private static OrdenCompra orden(String estado) {
        OrdenCompra o = new OrdenCompra();
        o.setId(5);
        o.setFechaCreacion(LocalDateTime.of(2026, 11, 24, 10, 0));
        o.setMes("2026-11");
        o.setPresupuesto(40_000_000);
        o.setEstado(estado);
        o.setDetalles(List.of(new DetalleOrdenCompra(1, "Aqua Brisa 100 ml", 180, 28000, "COMPRAR", "-"),
                new DetalleOrdenCompra(3, "Coco Tropical 60 ml", 40, 15000, "COMPRAR", "-")));
        return o;
    }

    @Test
    void crearCalculaUnidadesYCosto() {
        when(repositorio.crear(any(), eq("admin"))).thenReturn(5);
        OrdenCompra o = orden(OrdenCompra.PENDIENTE);
        assertEquals(5, servicio.crear(o, "admin"));
        assertEquals(220, o.getUnidades());
        assertEquals(180 * 28000 + 40 * 15000, o.getCostoTotal(), 0.001);
        assertEquals(1.0, registro.get("perfumeria.agentes.ordenes").tag("estado", "PENDIENTE").counter().count());
    }

    @Test
    void noSeCreaUnaOrdenVacia() {
        OrdenCompra o = orden(OrdenCompra.PENDIENTE);
        o.setDetalles(List.of());
        assertThrows(ReglaNegocioException.class, () -> servicio.crear(o, "admin"));
        verify(repositorio, never()).crear(any(), any());
    }

    @Test
    void recibirSumaElStockYAvisaAlAgenteReactivo() {
        when(repositorio.buscarPorId(5)).thenReturn(Optional.of(orden(OrdenCompra.PENDIENTE)));
        when(repositorio.cerrar(5, OrdenCompra.RECIBIDA, "admin")).thenReturn(true);

        servicio.recibir(5, "admin");

        verify(repositorio).sumarStock(1, 180, "admin");
        verify(repositorio).sumarStock(3, 40, "admin");
        verify(eventos).publishEvent(new InventarioCambiadoEvento(List.of(1, 3), "orden de compra 5 recibida"));
    }

    @Test
    void noSeRecibeDosVeces() {
        when(repositorio.buscarPorId(5)).thenReturn(Optional.of(orden(OrdenCompra.RECIBIDA)));
        when(repositorio.cerrar(anyInt(), any(), any())).thenReturn(false);

        assertThrows(ReglaNegocioException.class, () -> servicio.recibir(5, "admin"));
        verify(repositorio, never()).sumarStock(anyInt(), anyInt(), any());
        verify(eventos, never()).publishEvent(any());
    }

    @Test
    void anularNoTocaElStock() {
        when(repositorio.buscarPorId(5)).thenReturn(Optional.of(orden(OrdenCompra.PENDIENTE)));
        when(repositorio.cerrar(5, OrdenCompra.ANULADA, "admin")).thenReturn(true);
        servicio.anular(5, "admin");
        verify(repositorio, never()).sumarStock(anyInt(), anyInt(), any());
    }

    @Test
    void ordenInexistente() {
        when(repositorio.buscarPorId(99)).thenReturn(Optional.empty());
        assertThrows(ReglaNegocioException.class, () -> servicio.buscar(99));
    }
}
