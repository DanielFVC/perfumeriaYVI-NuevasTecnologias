package com.mycompany.perfumeriayvi.monitoreo;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Métricas de los agentes de IA para Prometheus y Grafana (fila "Agentes de IA" del tablero).
 *
 * Nombres en Prometheus:
 *   perfumeria_agentes_alertas{nivel="AGOTADO|STOCK_BAJO"}          alertas activas del agente reactivo
 *   perfumeria_agentes_mensajes_total{tipo="..."}                    mensajes entre agentes
 *   perfumeria_agentes_plan_costo_pesos / _presupuesto_pesos         último plan del agente deliberativo
 *   perfumeria_agentes_plan_unidades / _plan_aplazados               unidades y productos aplazados
 *   perfumeria_agentes_ordenes_total{estado="PENDIENTE|RECIBIDA|ANULADA"}
 *   perfumeria_agentes_microservicio_total{resultado="ok|error"}     llamadas a ms-inventario
 */
@Component
public class MetricasAgentes {

    private final MeterRegistry registro;
    private final AtomicInteger agotados = new AtomicInteger();
    private final AtomicInteger stockBajo = new AtomicInteger();
    private final AtomicLong costoPlan = new AtomicLong();
    private final AtomicLong presupuestoPlan = new AtomicLong();
    private final AtomicInteger unidadesPlan = new AtomicInteger();
    private final AtomicInteger aplazadosPlan = new AtomicInteger();

    public MetricasAgentes(MeterRegistry registro) {
        this.registro = registro;
        Gauge.builder("perfumeria.agentes.alertas", agotados, AtomicInteger::get)
                .description("Alertas activas del agente reactivo").tag("nivel", "AGOTADO").register(registro);
        Gauge.builder("perfumeria.agentes.alertas", stockBajo, AtomicInteger::get)
                .description("Alertas activas del agente reactivo").tag("nivel", "STOCK_BAJO").register(registro);
        Gauge.builder("perfumeria.agentes.plan.costo", costoPlan, AtomicLong::get)
                .description("Costo del último plan del agente deliberativo").baseUnit("pesos").register(registro);
        Gauge.builder("perfumeria.agentes.plan.presupuesto", presupuestoPlan, AtomicLong::get)
                .description("Presupuesto del último plan del agente deliberativo").baseUnit("pesos").register(registro);
        Gauge.builder("perfumeria.agentes.plan.unidades", unidadesPlan, AtomicInteger::get)
                .description("Unidades a comprar en el último plan").register(registro);
        Gauge.builder("perfumeria.agentes.plan.aplazados", aplazadosPlan, AtomicInteger::get)
                .description("Productos aplazados por presupuesto en el último plan").register(registro);
        for (String estado : new String[]{"PENDIENTE", "RECIBIDA", "ANULADA"}) {
            contador("perfumeria.agentes.ordenes", "Órdenes de compra por estado", "estado", estado);
        }
        contador("perfumeria.agentes.microservicio", "Llamadas del agente reactivo a ms-inventario", "resultado", "ok");
        contador("perfumeria.agentes.microservicio", "Llamadas del agente reactivo a ms-inventario", "resultado", "error");
    }

    private Counter contador(String nombre, String descripcion, String etiqueta, String valor) {
        return Counter.builder(nombre).description(descripcion).tag(etiqueta, valor).register(registro);
    }

    public void alertasActivas(int nuevosAgotados, int nuevosStockBajo) {
        agotados.set(nuevosAgotados);
        stockBajo.set(nuevosStockBajo);
    }

    public void mensajeEnviado(String tipo) {
        contador("perfumeria.agentes.mensajes", "Mensajes entre los agentes", "tipo", tipo).increment();
    }

    public void planGenerado(double presupuesto, double costo, int unidades, int aplazados) {
        presupuestoPlan.set(Math.round(presupuesto));
        costoPlan.set(Math.round(costo));
        unidadesPlan.set(unidades);
        aplazadosPlan.set(aplazados);
    }

    public void ordenCompra(String estado) {
        contador("perfumeria.agentes.ordenes", "Órdenes de compra por estado", "estado", estado).increment();
    }

    public void llamadaMicroservicio(boolean ok) {
        contador("perfumeria.agentes.microservicio", "Llamadas del agente reactivo a ms-inventario",
                "resultado", ok ? "ok" : "error").increment();
    }
}
