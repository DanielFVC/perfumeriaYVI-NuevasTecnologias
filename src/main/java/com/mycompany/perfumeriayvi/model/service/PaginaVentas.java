package com.mycompany.perfumeriayvi.model.service;

import com.mycompany.perfumeriayvi.model.entity.Venta;

import java.util.List;

/**
 * Una página del reporte de ventas (RF08).
 *
 * El reporte ya no carga todas las ventas de una vez: con el historial de DataMelt hay más de
 * 37.000 ventas, así que se muestran por páginas (RNF-R1, tiempo de respuesta).
 *
 * @param ventas        ventas de esta página
 * @param pagina        número de página (empieza en 1)
 * @param totalPaginas  cuántas páginas hay
 * @param totalVentas   cuántas ventas hay en total
 * @param totalVendido  suma de todas las ventas (no solo de esta página)
 */
public record PaginaVentas(List<Venta> ventas, int pagina, int totalPaginas, int totalVentas, double totalVendido) {
}
