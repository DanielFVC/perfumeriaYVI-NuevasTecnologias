package com.mycompany.perfumeriayvi.agentes;

import java.time.YearMonth;

/** Unidades vendidas de un producto en un mes (lo que el agente deliberativo "observa" del pasado). */
public record VentaMensual(int idProducto, YearMonth mes, int unidades) {
}
