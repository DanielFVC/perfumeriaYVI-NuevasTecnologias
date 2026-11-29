package com.mycompany.perfumeriayvi.agentes;

/**
 * Decisión del agente deliberativo para un producto.
 *
 * @param enCamino       unidades de órdenes de compra pendientes (ya pedidas, aún no llegan)
 * @param decision       COMPRAR, COMPRAR_PARCIAL (no alcanzó el presupuesto), APLAZAR o NO_COMPRAR
 * @param justificacion  por qué tomó esa decisión, en palabras
 */
public record LineaPlan(int idProducto, String producto, String categoria, int stock, int enCamino, double tendencia,
                        double indiceTemporada, int pronostico, int stockSeguridad, int necesidad,
                        int puntoReorden, double coberturaDias, boolean urgente, int prioridad,
                        int comprar, double precioCompra, double costo, String decision,
                        String justificacion) {
}
