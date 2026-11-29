package com.mycompany.perfumeriayvi.viewmodel;

import com.mycompany.perfumeriayvi.agentes.AgenteDeliberativoCompras;
import com.mycompany.perfumeriayvi.agentes.AgenteReactivoStock;
import com.mycompany.perfumeriayvi.agentes.AlertaStock;
import com.mycompany.perfumeriayvi.agentes.CanalAgentes;
import com.mycompany.perfumeriayvi.agentes.LineaPlan;
import com.mycompany.perfumeriayvi.agentes.MensajeAgente;
import com.mycompany.perfumeriayvi.agentes.PlanCompras;

import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * ViewModel de la pantalla de agentes de IA (agentes.jsp).
 *
 * Muestra lo que percibe y decide el agente reactivo, el plan del agente deliberativo y la
 * conversación entre los dos. Comandos: revisar inventario (reactivo) y planificar compras (deliberativo).
 */
@Component
@Scope("prototype")
public class AgentesViewModel extends ViewModelBase {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AgenteReactivoStock reactivo;
    private final AgenteDeliberativoCompras deliberativo;
    private final CanalAgentes canal;

    private PlanCompras plan;
    private double presupuesto;

    public AgentesViewModel(AgenteReactivoStock reactivo, AgenteDeliberativoCompras deliberativo, CanalAgentes canal) {
        this.reactivo = reactivo;
        this.deliberativo = deliberativo;
        this.canal = canal;
        this.presupuesto = deliberativo.getPresupuestoPorDefecto();
    }

    /** Carga la pantalla; si el agente deliberativo aún no ha planificado, le pide un primer plan. */
    public void cargar() {
        ejecutar(() -> {
            plan = deliberativo.getUltimoPlan();
            if (plan == null) {
                plan = deliberativo.planificar(presupuesto);
            }
            presupuesto = plan.presupuesto();
        }, null);
    }

    /** Comando: el agente deliberativo vuelve a planificar con otro presupuesto. */
    public boolean planificar(double nuevoPresupuesto) {
        presupuesto = nuevoPresupuesto;
        return ejecutar(() -> plan = deliberativo.planificar(nuevoPresupuesto),
                "El agente deliberativo armó un nuevo plan de compras.");
    }

    /** Comando: el usuario aprueba el último plan y el agente deliberativo crea la orden de compra. */
    public boolean aprobarPlan(String usuario) {
        int[] id = new int[1];
        boolean ok = ejecutar(() -> id[0] = deliberativo.aprobarUltimoPlan(usuario), null);
        if (ok) {
            ejecutar(() -> { }, "Plan aprobado: se creó la orden de compra " + id[0]
                    + ". Cuando llegue la mercancía, recíbela en Órdenes de compra.");
        }
        return ok;
    }

    /** Comando: el agente reactivo revisa todo el inventario ahora. */
    public boolean revisarInventario() {
        int[] alertas = new int[1];
        boolean ok = ejecutar(() -> alertas[0] = reactivo.revisarInventario(), null);
        if (ok) {
            ejecutar(() -> { }, "El agente reactivo revisó el inventario: " + alertas[0] + " alerta(s) activa(s).");
        }
        return ok;
    }

    public PlanCompras getPlan() { return plan; }
    public double getPresupuesto() { return presupuesto; }
    public String getMesPlan() {
        return plan == null ? "" : AgenteDeliberativoCompras.nombreMes(YearMonth.parse(plan.mes()));
    }
    public List<LineaPlan> getLineasConCompra() {
        return plan == null ? List.of() : plan.lineas().stream().filter(l -> l.necesidad() > 0).toList();
    }
    public Integer getOrdenDelPlan() { return deliberativo.getOrdenDelUltimoPlan(); }
    public boolean isMicroservicioHabilitado() { return reactivo.isMicroservicioHabilitado(); }
    public String getUrlMicroservicio() { return reactivo.getUrlMicroservicio(); }
    public List<String> getRazonamiento() { return plan == null ? List.of() : plan.razonamiento(); }
    public List<String> getMetas() { return deliberativo.metas(); }
    public int getDiasEntrega() { return deliberativo.getDiasEntrega(); }

    public List<AlertaStock> getAlertas() { return reactivo.alertasActivas(); }
    public List<String> getReglas() { return reactivo.reglas(); }
    public int getPercepciones() { return reactivo.getPercepciones(); }
    public int getPuntosAjustados() { return reactivo.puntosReorden().size(); }
    public String getUltimaRevision() {
        return reactivo.getUltimaRevision() == null ? "aún no" : reactivo.getUltimaRevision().format(HORA);
    }

    public List<MensajeAgente> getMensajes() {
        return canal.historial().stream().limit(60).toList();
    }
    public String hora(MensajeAgente m) { return m.fecha().format(HORA); }
    public boolean deReactivo(MensajeAgente m) { return CanalAgentes.REACTIVO.equals(m.de()); }
    public boolean deMicroservicio(MensajeAgente m) { return CanalAgentes.MS_INVENTARIO.equals(m.de()); }
}
