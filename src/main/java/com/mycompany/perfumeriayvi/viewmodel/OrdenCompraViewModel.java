package com.mycompany.perfumeriayvi.viewmodel;

import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;
import com.mycompany.perfumeriayvi.model.service.OrdenCompraService;

import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * ViewModel de las órdenes de compra (ordenes_compra.jsp): las genera el agente deliberativo al
 * aprobar un plan; al recibirlas sube el stock y el agente reactivo retira sus alertas.
 */
@Component
@Scope("prototype")
public class OrdenCompraViewModel extends ViewModelBase {

    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final OrdenCompraService servicio;
    private List<OrdenCompra> ordenes = List.of();

    public OrdenCompraViewModel(OrdenCompraService servicio) {
        this.servicio = servicio;
    }

    public void cargar() {
        ejecutar(() -> ordenes = servicio.listar(), null);
    }

    public boolean recibir(int id, String usuario) {
        return ejecutar(() -> servicio.recibir(id, usuario),
                "Orden " + id + " recibida: el stock se actualizó y el agente reactivo revisó esos productos.");
    }

    public boolean anular(int id, String usuario) {
        return ejecutar(() -> servicio.anular(id, usuario), "Orden " + id + " anulada.");
    }

    public List<OrdenCompra> getOrdenes() { return ordenes; }

    public long getPendientes() {
        return ordenes.stream().filter(OrdenCompra::isPendiente).count();
    }

    public String fecha(LocalDateTime fecha) {
        return fecha == null ? "" : fecha.format(FORMATO);
    }
}
