package com.mycompany.perfumeriayvi.model.repository;

import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Persistencia de las órdenes de compra que genera el agente deliberativo. */
public interface OrdenCompraRepository {

    int crear(OrdenCompra orden, String usuario);

    List<OrdenCompra> listar();

    Optional<OrdenCompra> buscarPorId(int id);

    /** Cambia el estado solo si la orden sigue PENDIENTE. @return true si cambió. */
    boolean cerrar(int id, String nuevoEstado, String usuario);

    /** Suma al stock las unidades recibidas. */
    void sumarStock(int idProducto, int cantidad, String usuario);

    /** Unidades pedidas que todavía no llegan, por producto (órdenes PENDIENTE). */
    Map<Integer, Integer> unidadesEnCamino();
}
