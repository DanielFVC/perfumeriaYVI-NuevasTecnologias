package com.mycompany.perfumeriayvi.model.service;

import com.mycompany.perfumeriayvi.model.entity.DetalleOrdenCompra;
import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;
import com.mycompany.perfumeriayvi.model.repository.OrdenCompraRepository;
import com.mycompany.perfumeriayvi.monitoreo.MetricasAgentes;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static com.mycompany.perfumeriayvi.model.service.Validaciones.exigir;

/**
 * Reglas de negocio de las órdenes de compra (cierra el ciclo del agente deliberativo):
 * el plan aprobado se vuelve una orden PENDIENTE; al recibir la mercancía el stock sube y el
 * agente reactivo lo percibe (retira sus alertas con la regla R3).
 */
@Service
public class OrdenCompraService {

    private final OrdenCompraRepository repositorio;
    private final ApplicationEventPublisher eventos;
    private final MetricasAgentes metricas;

    public OrdenCompraService(OrdenCompraRepository repositorio, ApplicationEventPublisher eventos,
                              MetricasAgentes metricas) {
        this.repositorio = repositorio;
        this.eventos = eventos;
        this.metricas = metricas;
    }

    /** Guarda una orden nueva en estado PENDIENTE. */
    public int crear(OrdenCompra orden, String usuario) {
        exigir(orden.getDetalles() != null && !orden.getDetalles().isEmpty(),
                "El plan no tiene productos para comprar.");
        int unidades = orden.getDetalles().stream().mapToInt(DetalleOrdenCompra::getCantidad).sum();
        double costo = orden.getDetalles().stream().mapToDouble(DetalleOrdenCompra::getSubtotal).sum();
        orden.setUnidades(unidades);
        orden.setCostoTotal(costo);
        int id = repositorio.crear(orden, usuario);
        metricas.ordenCompra(OrdenCompra.PENDIENTE);
        return id;
    }

    public List<OrdenCompra> listar() {
        return repositorio.listar();
    }

    public OrdenCompra buscar(int id) {
        return repositorio.buscarPorId(id)
                .orElseThrow(() -> new ReglaNegocioException("La orden de compra no existe."));
    }

    /** Llegó la mercancía: suma el stock de cada producto y avisa al agente reactivo. */
    @Transactional
    public OrdenCompra recibir(int id, String usuario) {
        OrdenCompra orden = buscar(id);
        exigir(repositorio.cerrar(id, OrdenCompra.RECIBIDA, usuario),
                "Solo se puede recibir una orden PENDIENTE (la orden " + id + " está " + orden.getEstado() + ").");
        for (DetalleOrdenCompra d : orden.getDetalles()) {
            repositorio.sumarStock(d.getIdProducto(), d.getCantidad(), usuario);
        }
        metricas.ordenCompra(OrdenCompra.RECIBIDA);
        List<Integer> ids = orden.getDetalles().stream().map(DetalleOrdenCompra::getIdProducto).toList();
        eventos.publishEvent(new InventarioCambiadoEvento(ids, "orden de compra " + id + " recibida"));
        return orden;
    }

    /** Cancela una orden PENDIENTE (no cambia el stock). */
    public void anular(int id, String usuario) {
        OrdenCompra orden = buscar(id);
        exigir(repositorio.cerrar(id, OrdenCompra.ANULADA, usuario),
                "Solo se puede anular una orden PENDIENTE (la orden " + id + " está " + orden.getEstado() + ").");
        metricas.ordenCompra(OrdenCompra.ANULADA);
    }

    /** Unidades pedidas que aún no llegan, por producto (creencia del agente deliberativo). */
    public Map<Integer, Integer> unidadesEnCamino() {
        return repositorio.unidadesEnCamino();
    }
}
