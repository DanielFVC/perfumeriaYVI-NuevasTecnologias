package com.mycompany.perfumeriayvi.agentes;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Plan de compras que produce el agente deliberativo.
 *
 * @param mes                mes que se planifica (aaaa-mm)
 * @param presupuesto        meta: no gastar más de esto
 * @param costoNecesario     lo que costaría comprar todo lo que se necesita
 * @param costoPlan          lo que cuesta el plan elegido
 * @param unidadesPlan       unidades a comprar
 * @param productosCompletos productos que se compran completos
 * @param productosParciales productos que se compran solo en parte por el presupuesto
 * @param productosAplazados productos que se necesitan pero quedan para la siguiente compra
 * @param mesesHistoria      meses de ventas con los que se entrenó el modelo
 * @param fuenteTemporada    de dónde salieron los índices de temporada
 * @param razonamiento       pasos que siguió el agente para decidir
 */
public record PlanCompras(String mes, LocalDateTime generado, double presupuesto, double costoNecesario,
                          double costoPlan, int unidadesPlan, int productosCompletos, int productosParciales,
                          int productosAplazados, int mesesHistoria, String fuenteTemporada,
                          List<String> razonamiento, List<LineaPlan> lineas) {

    public double getSaldo() {
        return presupuesto - costoPlan;
    }

    public boolean isAlcanzaPresupuesto() {
        return costoNecesario <= presupuesto;
    }
}
