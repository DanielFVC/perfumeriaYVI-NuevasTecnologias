package com.mycompany.perfumeriayvi.agentes;

import java.util.List;

/** Historial de ventas agrupado por producto y mes, para el agente deliberativo. */
public interface HistorialVentasRepository {

    List<VentaMensual> ventasMensuales();

    /** Unidades vendidas por día de un producto en los últimos días con ventas (sensor del agente reactivo). */
    default double ventasDiariasRecientes(int idProducto, int dias) {
        return 0;
    }
}
