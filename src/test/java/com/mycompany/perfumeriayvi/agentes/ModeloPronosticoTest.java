package com.mycompany.perfumeriayvi.agentes;

import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas del modelo interno del agente deliberativo (tendencia × temporada). */
class ModeloPronosticoTest {

    private static final double[] TEMPORADA = {0.7, 1.0, 0.8, 0.8, 1.4, 0.8, 0.8, 0.8, 1.3, 0.9, 1.0, 1.7};

    @Test
    void minimosCuadradosEncuentraLaRecta() {
        double[] x = {0, 1, 2, 3, 4};
        double[] y = {2, 5, 8, 11, 14}; // y = 2 + 3x
        ModeloPronostico.Recta r = ModeloPronostico.recta(x, y);
        assertEquals(2, r.a(), 1e-9);
        assertEquals(3, r.b(), 1e-9);
        assertEquals(17, r.valor(5), 1e-9);
    }

    @Test
    void aprendeTendenciaYTemporadaConTresAniosDeVentas() {
        YearMonth inicio = YearMonth.of(2024, 1);
        List<VentaMensual> ventas = new ArrayList<>();
        for (int t = 0; t < 34; t++) {
            YearMonth mes = inicio.plusMonths(t);
            double unidades = (100 + 2 * t) * TEMPORADA[mes.getMonthValue() - 1];
            ventas.add(new VentaMensual(1, mes, (int) Math.round(unidades)));
        }
        ModeloPronostico modelo = ModeloPronostico.entrenar(Map.of(1, "Original"), ventas, YearMonth.of(2026, 10));

        assertEquals(34, modelo.getMeses());
        assertFalse(modelo.usaConocimientoPrevio("Original"));
        double[] indices = modelo.indices("Original");
        assertTrue(indices[11] > 1.6, "diciembre debe ser temporada alta: " + indices[11]);
        assertTrue(indices[0] < 0.8, "enero debe ser temporada baja: " + indices[0]);
        // Diciembre 2026 es el mes 35: (100 + 2·35) × 1,7 ≈ 289
        ModeloPronostico.Pronostico p = modelo.pronosticar(1, YearMonth.of(2026, 12));
        assertEquals(289, p.unidades(), 10);
        assertEquals(2, modelo.parametros(1).b(), 0.3);
    }

    @Test
    void sinUnAnioDeVentasUsaElConocimientoPrevioDeDataMelt() {
        List<VentaMensual> ventas = List.of(
                new VentaMensual(1, YearMonth.of(2026, 5), 30),
                new VentaMensual(1, YearMonth.of(2026, 6), 20),
                new VentaMensual(1, YearMonth.of(2026, 7), 21));
        ModeloPronostico modelo = ModeloPronostico.entrenar(Map.of(1, "Réplica Triple A"), ventas, YearMonth.of(2026, 7));

        assertTrue(modelo.usaConocimientoPrevio("Réplica Triple A"));
        assertArrayEquals(ModeloPronostico.CONOCIMIENTO_PREVIO.get("Réplica Triple A"), modelo.indices("Réplica Triple A"));
        assertTrue(modelo.pronosticar(1, YearMonth.of(2026, 8)).unidades() > 0);
    }

    @Test
    void productoSinVentasNoTienePronostico() {
        ModeloPronostico modelo = ModeloPronostico.entrenar(Map.of(1, "Kits", 2, "Kits"),
                List.of(new VentaMensual(1, YearMonth.of(2026, 1), 5)), YearMonth.of(2026, 3));
        assertEquals(0, modelo.pronosticar(2, YearMonth.of(2026, 4)).unidades(), 1e-9);
        assertEquals(0, modelo.pronosticar(99, YearMonth.of(2026, 4)).unidades(), 1e-9);
    }
}
