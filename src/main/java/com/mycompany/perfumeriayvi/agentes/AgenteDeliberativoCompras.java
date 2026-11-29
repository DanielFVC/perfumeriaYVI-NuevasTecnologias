package com.mycompany.perfumeriayvi.agentes;

import com.mycompany.perfumeriayvi.model.entity.DetalleOrdenCompra;
import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;
import com.mycompany.perfumeriayvi.model.entity.Producto;
import com.mycompany.perfumeriayvi.model.repository.ProductoRepository;
import com.mycompany.perfumeriayvi.model.service.OrdenCompraService;
import com.mycompany.perfumeriayvi.model.service.ReglaNegocioException;
import com.mycompany.perfumeriayvi.monitoreo.MetricasAgentes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AGENTE DELIBERATIVO de compras (agente basado en metas, arquitectura creencias → metas → plan).
 *
 * <ul>
 *   <li><b>Creencias</b> (modelo interno del mundo): historial de ventas por mes, stock y precio de
 *       compra de cada producto, unidades ya pedidas que vienen en camino (órdenes pendientes), el
 *       {@link ModeloPronostico} entrenado con ese historial y las solicitudes del agente reactivo.</li>
 *   <li><b>Metas</b>: (1) que no falte ningún producto el próximo mes, (2) no comprar de más,
 *       (3) no pasarse del presupuesto.</li>
 *   <li><b>Deliberación</b>: pronostica la demanda de cada producto, calcula cuánto necesita
 *       (pronóstico + stock de seguridad − stock − en camino), ordena por prioridad (primero lo que pidió el
 *       agente reactivo y lo que se agota antes) y reparte el presupuesto. Si no alcanza, compra
 *       una parte o aplaza, y explica cada decisión.</li>
 *   <li><b>Acciones</b>: entrega el plan de compras, contesta las solicitudes del agente reactivo,
 *       le ajusta los puntos de reorden con el pronóstico y, cuando el usuario aprueba el plan, lo
 *       convierte en una orden de compra.</li>
 * </ul>
 */
@Component
public class AgenteDeliberativoCompras {

    private static final Logger LOG = LoggerFactory.getLogger(AgenteDeliberativoCompras.class);
    private static final Locale ES = Locale.forLanguageTag("es-CO");
    private static final DateTimeFormatter FORMATO_MES = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", ES);
    private static final Duration VIGENCIA_CREENCIAS = Duration.ofMinutes(10);

    public static final String COMPRAR = "COMPRAR";
    public static final String COMPRAR_PARCIAL = "COMPRAR_PARCIAL";
    public static final String APLAZAR = "APLAZAR";
    public static final String NO_COMPRAR = "NO_COMPRAR";

    private final ProductoRepository productos;
    private final HistorialVentasRepository historial;
    private final CanalAgentes canal;
    private final Clock reloj;
    private final OrdenCompraService ordenes;
    private final MetricasAgentes metricas;
    private final double presupuestoPorDefecto;
    private final int diasEntrega;
    private final double z;

    // Creencias
    private ModeloPronostico modelo;
    private YearMonth mesObjetivo;
    private LocalDateTime fechaCreencias;
    private Map<Integer, Integer> enCamino = Map.of();
    private final Set<Integer> solicitudes = ConcurrentHashMap.newKeySet();
    private volatile PlanCompras ultimoPlan;
    private volatile Integer ordenDelUltimoPlan;

    public AgenteDeliberativoCompras(ProductoRepository productos, HistorialVentasRepository historial,
                                     CanalAgentes canal, Clock reloj, OrdenCompraService ordenes,
                                     MetricasAgentes metricas,
                                     @Value("${agentes.deliberativo.presupuesto:40000000}") double presupuestoPorDefecto,
                                     @Value("${agentes.deliberativo.dias-entrega:7}") int diasEntrega,
                                     @Value("${agentes.deliberativo.nivel-servicio-z:1.65}") double z) {
        this.productos = productos;
        this.historial = historial;
        this.canal = canal;
        this.reloj = reloj;
        this.ordenes = ordenes;
        this.metricas = metricas;
        this.presupuestoPorDefecto = presupuestoPorDefecto;
        this.diasEntrega = diasEntrega;
        this.z = z;
    }

    // ------------------------------------------------------------------ CREENCIAS

    /** Actualiza el modelo del mundo: vuelve a leer las ventas y "entrena" el pronóstico. */
    synchronized void actualizarCreencias(boolean forzar) {
        LocalDateTime ahora = LocalDateTime.now(reloj);
        if (!forzar && modelo != null && fechaCreencias != null && fechaCreencias.plus(VIGENCIA_CREENCIAS).isAfter(ahora)) {
            return;
        }
        Map<Integer, String> categorias = new HashMap<>();
        for (Producto p : productos.listar()) {
            categorias.put(p.getId(), p.getCategoria());
        }
        enCamino = ordenes.unidadesEnCamino();
        mesObjetivo = YearMonth.now(reloj);
        modelo = ModeloPronostico.entrenar(categorias, historial.ventasMensuales(), mesObjetivo.minusMonths(1));
        fechaCreencias = ahora;
    }

    // ------------------------------------------------------------------ DELIBERACIÓN

    /** Arma el plan de compras del mes con el presupuesto indicado. */
    public synchronized PlanCompras planificar(double presupuesto) {
        if (presupuesto <= 0) {
            throw new ReglaNegocioException("El presupuesto debe ser mayor a cero.");
        }
        actualizarCreencias(true);
        List<String> razonamiento = new ArrayList<>();
        int unidadesEnCamino = enCamino.values().stream().mapToInt(Integer::intValue).sum();
        razonamiento.add(String.format(ES, "1. Creencias: aprendí de %d meses de ventas (%s a %s), del stock actual de cada producto y de %d unidades que ya vienen en camino por órdenes pendientes.",
                modelo.getMeses(), modelo.getInicio(), mesObjetivo.minusMonths(1), unidadesEnCamino));

        // Meta 1: que no falte → cuánto necesita cada producto
        List<LineaPlan> evaluadas = new ArrayList<>();
        for (Producto p : productos.listar()) {
            evaluadas.add(evaluar(p, solicitudes.contains(p.getId())));
        }
        double costoNecesario = evaluadas.stream().mapToDouble(l -> l.necesidad() * l.precioCompra()).sum();
        razonamiento.add(String.format(ES, "2. Pronostiqué %s con tendencia × temporada (%s) y calculé lo que necesita cada producto: pronóstico + seguridad − stock − en camino.",
                nombreMes(mesObjetivo), fuenteTemporada()));
        razonamiento.add(String.format(ES, "3. Comprar todo lo necesario costaría $%,.0f y el presupuesto es $%,.0f.",
                costoNecesario, presupuesto));

        // Prioridad: lo que pidió el agente reactivo, luego lo que se agota antes
        evaluadas.sort(Comparator.comparing(LineaPlan::urgente).reversed()
                .thenComparingDouble(LineaPlan::coberturaDias)
                .thenComparing(Comparator.comparingInt(LineaPlan::necesidad).reversed()));
        razonamiento.add("4. Ordené por prioridad: primero los productos que me reportó el agente reactivo y después los que se agotan en menos días.");

        // Meta 3: no pasarse del presupuesto → repartirlo en ese orden
        double restante = presupuesto;
        List<LineaPlan> lineas = new ArrayList<>();
        int prioridad = 0;
        for (LineaPlan l : evaluadas) {
            int comprar;
            String decision;
            String motivo;
            if (l.necesidad() == 0) {
                comprar = 0;
                decision = NO_COMPRAR;
                motivo = "El stock alcanza para el mes: no compro (meta: no comprar de más).";
            } else if (l.necesidad() * l.precioCompra() <= restante) {
                comprar = l.necesidad();
                decision = COMPRAR;
                motivo = "Compro todo lo que necesita.";
            } else {
                comprar = (int) Math.floor(restante / l.precioCompra());
                decision = comprar > 0 ? COMPRAR_PARCIAL : APLAZAR;
                motivo = comprar > 0
                        ? String.format(ES, "El presupuesto no alcanza: compro %d de %d unidades.", comprar, l.necesidad())
                        : "Ya no queda presupuesto: lo aplazo para la siguiente compra.";
            }
            restante -= comprar * l.precioCompra();
            lineas.add(new LineaPlan(l.idProducto(), l.producto(), l.categoria(), l.stock(), l.enCamino(), l.tendencia(),
                    l.indiceTemporada(), l.pronostico(), l.stockSeguridad(), l.necesidad(), l.puntoReorden(),
                    l.coberturaDias(), l.urgente(), l.necesidad() > 0 ? ++prioridad : 0, comprar, l.precioCompra(),
                    comprar * l.precioCompra(), decision, l.justificacion() + " " + motivo));
        }
        double costoPlan = presupuesto - restante;
        int unidades = lineas.stream().mapToInt(LineaPlan::comprar).sum();
        int completos = contar(lineas, COMPRAR);
        int parciales = contar(lineas, COMPRAR_PARCIAL);
        int aplazados = contar(lineas, APLAZAR);
        razonamiento.add(String.format(ES, "5. Plan: %d unidades por $%,.0f; %d productos completos, %d parciales, %d aplazados y %d no necesitan compra.",
                unidades, costoPlan, completos, parciales, aplazados, contar(lineas, NO_COMPRAR)));
        razonamiento.add("6. Le envié al agente reactivo los nuevos puntos de reorden para que sus reglas usen el pronóstico.");

        PlanCompras plan = new PlanCompras(mesObjetivo.toString(), LocalDateTime.now(reloj), presupuesto,
                costoNecesario, costoPlan, unidades, completos, parciales, aplazados, modelo.getMeses(),
                fuenteTemporada(), razonamiento, lineas);
        ultimoPlan = plan;
        ordenDelUltimoPlan = null;
        metricas.planGenerado(presupuesto, costoPlan, unidades, aplazados);

        // Acciones: ajustar las reglas del agente reactivo e informar el plan
        Map<Integer, Integer> puntos = new HashMap<>();
        lineas.forEach(l -> puntos.put(l.idProducto(), l.puntoReorden()));
        canal.enviar(CanalAgentes.DELIBERATIVO, CanalAgentes.REACTIVO, TipoMensaje.AJUSTE_PUNTOS_REORDEN, 0, null,
                puntos.size(), String.format(ES, "Actualiza tus reglas: nuevos puntos de reorden de %d productos (demanda diaria × %d días de entrega + seguridad).",
                        puntos.size(), diasEntrega), puntos);
        canal.enviar(CanalAgentes.DELIBERATIVO, CanalAgentes.USUARIO, TipoMensaje.PLAN_GENERADO, 0, null, unidades,
                String.format(ES, "Plan de %s listo: %d unidades por $%,.0f de un presupuesto de $%,.0f.",
                        nombreMes(mesObjetivo), unidades, costoPlan, presupuesto), null);
        lineas.stream().filter(l -> l.comprar() > 0).forEach(l -> solicitudes.remove(l.idProducto()));
        return plan;
    }

    /** Evalúa un producto: pronóstico, seguridad, necesidad, punto de reorden y cobertura. */
    LineaPlan evaluar(Producto p, boolean urgente) {
        ModeloPronostico.Pronostico pr = modelo.pronosticar(p.getId(), mesObjetivo);
        ModeloPronostico.ParametrosProducto par = modelo.parametros(p.getId());
        double errorTipico = par == null ? 0 : par.errorTipico();
        int seguridad = (int) Math.ceil(z * errorTipico);
        int pedidas = enCamino.getOrDefault(p.getId(), 0);
        int necesidad = Math.max(0, (int) Math.ceil(pr.unidades() + seguridad - p.getStock() - pedidas));
        double demandaDiaria = pr.unidades() / mesObjetivo.lengthOfMonth();
        double cobertura = demandaDiaria > 0 ? (p.getStock() + pedidas) / demandaDiaria : 999;
        int punto = Math.max(p.getStockMinimo(), (int) Math.ceil(demandaDiaria * diasEntrega + seguridad));
        String justificacion = String.format(ES,
                "Pronóstico %d und (tendencia %.1f × temporada %.2f) + seguridad %d (%.2f × error típico %.1f) − stock %d%s = necesita %d. Alcanza para %.0f días.%s",
                Math.round(pr.unidades()), pr.tendencia(), pr.indice(), seguridad, z, errorTipico, p.getStock(),
                pedidas > 0 ? " − en camino " + pedidas : "", necesidad, Math.min(cobertura, 999),
                urgente ? " El agente reactivo lo reportó." : "");
        return new LineaPlan(p.getId(), p.getNombre(), p.getCategoria(), p.getStock(), pedidas, pr.tendencia(), pr.indice(),
                (int) Math.round(pr.unidades()), seguridad, necesidad, punto, cobertura, urgente, 0, necesidad,
                p.getPrecioCompra(), necesidad * p.getPrecioCompra(), necesidad > 0 ? COMPRAR : NO_COMPRAR,
                justificacion);
    }

    // ------------------------------------------------------------------ MENSAJES DEL OTRO AGENTE

    /** Atiende las solicitudes del agente reactivo: delibera solo sobre ese producto y le contesta. */
    @EventListener
    public void recibir(MensajeAgente mensaje) {
        if (!CanalAgentes.DELIBERATIVO.equals(mensaje.para()) || mensaje.tipo() != TipoMensaje.SOLICITUD_COMPRA) {
            return;
        }
        solicitudes.add(mensaje.idProducto());
        try {
            productos.buscarPorId(mensaje.idProducto()).ifPresent(this::responderSolicitud);
        } catch (RuntimeException e) {
            LOG.warn("El agente deliberativo no pudo atender la solicitud de {}: {}", mensaje.producto(), e.getMessage());
        }
    }

    private synchronized void responderSolicitud(Producto p) {
        actualizarCreencias(false);
        LineaPlan l = evaluar(p, true);
        String texto = l.necesidad() > 0
                ? String.format(ES, "Recomiendo pedir %d unidades. %s", l.necesidad(), l.justificacion())
                : "Con el pronóstico el stock todavía alcanza: no recomiendo comprar aún. " + l.justificacion();
        canal.enviar(CanalAgentes.DELIBERATIVO, CanalAgentes.REACTIVO, TipoMensaje.RESPUESTA_COMPRA,
                p.getId(), p.getNombre(), l.necesidad(), texto, null);
        canal.enviar(CanalAgentes.DELIBERATIVO, CanalAgentes.REACTIVO, TipoMensaje.AJUSTE_PUNTOS_REORDEN,
                p.getId(), p.getNombre(), l.puntoReorden(),
                String.format(ES, "Para %s usa punto de reorden %d (antes era %d).", p.getNombre(), l.puntoReorden(), p.getStockMinimo()),
                Map.of(p.getId(), l.puntoReorden()));
    }

    // ------------------------------------------------------------------ CERRAR EL CICLO: ORDEN DE COMPRA

    /** El usuario aprueba el último plan: el agente lo convierte en una orden de compra PENDIENTE. */
    public synchronized int aprobarUltimoPlan(String usuario) {
        PlanCompras plan = ultimoPlan;
        if (plan == null) {
            throw new ReglaNegocioException("Todavía no hay un plan para aprobar.");
        }
        if (ordenDelUltimoPlan != null) {
            throw new ReglaNegocioException("Este plan ya se aprobó en la orden de compra " + ordenDelUltimoPlan + ".");
        }
        OrdenCompra orden = new OrdenCompra();
        orden.setFechaCreacion(LocalDateTime.now(reloj));
        orden.setMes(plan.mes());
        orden.setPresupuesto(plan.presupuesto());
        orden.setOrigen("Agente deliberativo");
        List<DetalleOrdenCompra> detalles = new ArrayList<>();
        plan.lineas().stream().filter(l -> l.comprar() > 0).forEach(l -> detalles.add(new DetalleOrdenCompra(
                l.idProducto(), l.producto(), l.comprar(), l.precioCompra(), l.decision(), l.justificacion())));
        orden.setDetalles(detalles);
        int id = ordenes.crear(orden, usuario);
        ordenDelUltimoPlan = id;
        fechaCreencias = null; // las unidades en camino cambiaron: debe volver a mirar el mundo
        canal.enviar(CanalAgentes.DELIBERATIVO, CanalAgentes.USUARIO, TipoMensaje.ORDEN_COMPRA, 0, null,
                orden.getUnidades(), String.format(ES, "%s aprobó el plan de %s: orden de compra %d con %d unidades por $%,.0f. Quedan en camino hasta que se reciban.",
                        usuario, nombreMes(YearMonth.parse(plan.mes())), id, orden.getUnidades(), orden.getCostoTotal()), null);
        return id;
    }

    /** Planifica solo todos los días a las 6:00 a. m. con el presupuesto por defecto. */
    @Scheduled(cron = "${agentes.deliberativo.cron:0 0 6 * * *}", zone = "America/Bogota")
    public void planificarProgramado() {
        try {
            planificar(presupuestoPorDefecto);
        } catch (RuntimeException e) {
            LOG.warn("El agente deliberativo no pudo planificar: {}", e.getMessage());
        }
    }

    // ------------------------------------------------------------------ ESTADO PARA LA VISTA

    private static int contar(List<LineaPlan> lineas, String decision) {
        return (int) lineas.stream().filter(l -> l.decision().equals(decision)).count();
    }

    private String fuenteTemporada() {
        long previos = productos.listar().stream().map(Producto::getCategoria).distinct()
                .filter(modelo::usaConocimientoPrevio).count();
        return previos == 0 ? "índices calculados con las ventas de la base de datos"
                : "índices de DataMelt como conocimiento previo (aún no hay un año de ventas)";
    }

    public static String nombreMes(YearMonth mes) {
        return mes.format(FORMATO_MES);
    }

    public PlanCompras getUltimoPlan() { return ultimoPlan; }
    public Integer getOrdenDelUltimoPlan() { return ordenDelUltimoPlan; }
    public double getPresupuestoPorDefecto() { return presupuestoPorDefecto; }
    public int getDiasEntrega() { return diasEntrega; }
    public Set<Integer> getSolicitudes() { return Set.copyOf(solicitudes); }

    public List<String> metas() {
        return List.of("Que no falte ningún producto el próximo mes",
                "No comprar de más (solo lo que dice el pronóstico más el colchón)",
                "No pasarse del presupuesto");
    }
}
