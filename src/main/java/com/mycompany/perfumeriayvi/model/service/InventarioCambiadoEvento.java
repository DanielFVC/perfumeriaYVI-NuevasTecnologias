package com.mycompany.perfumeriayvi.model.service;

import java.util.List;

/**
 * Evento que publica {@link VentaService} cuando una venta cambia el stock de uno o varios productos.
 *
 * Es la "percepción" del agente reactivo de stock: así el agente se entera de cada venta sin que
 * el servicio de ventas lo conozca (bajo acoplamiento).
 *
 * @param idsProductos productos cuyo stock cambió
 * @param origen       qué operación lo produjo (venta registrada, corregida o anulada)
 */
public record InventarioCambiadoEvento(List<Integer> idsProductos, String origen) {
}
