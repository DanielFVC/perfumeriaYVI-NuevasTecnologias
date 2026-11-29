package com.mycompany.perfumeriayvi.view.binder;

import com.mycompany.perfumeriayvi.agentes.AgenteDeliberativoCompras;
import com.mycompany.perfumeriayvi.agentes.AgenteReactivoStock;
import com.mycompany.perfumeriayvi.agentes.AlertaStock;
import com.mycompany.perfumeriayvi.agentes.CanalAgentes;
import com.mycompany.perfumeriayvi.agentes.MensajeAgente;
import com.mycompany.perfumeriayvi.agentes.PlanCompras;
import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;
import com.mycompany.perfumeriayvi.model.service.OrdenCompraService;
import com.mycompany.perfumeriayvi.model.service.ReglaNegocioException;
import com.mycompany.perfumeriayvi.seguridad.Modulo;
import com.mycompany.perfumeriayvi.seguridad.PermiteTokenApi;
import com.mycompany.perfumeriayvi.seguridad.RequiereAcceso;
import com.mycompany.perfumeriayvi.seguridad.TokenApi;
import com.mycompany.perfumeriayvi.seguridad.UsuarioSesion;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * API REST de los agentes de IA (JSON).
 *
 * Acceso: con sesión iniciada y permiso del módulo PRODUCTOS, o desde otro sistema con la cabecera
 * {@code X-API-Key: <AGENTES_API_TOKEN>} (sin sesión ni token CSRF).
 *
 * Consultar (GET):
 * <ul>
 *   <li>/api/agentes/estado → resumen de los dos agentes</li>
 *   <li>/api/agentes/alertas → alertas activas del agente reactivo</li>
 *   <li>/api/agentes/mensajes → conversación entre los agentes</li>
 *   <li>/api/agentes/plan → último plan del agente deliberativo</li>
 *   <li>/api/agentes/ordenes → órdenes de compra</li>
 * </ul>
 * Ejecutar (POST):
 * <ul>
 *   <li>/api/agentes/revisar → el agente reactivo revisa todo el inventario</li>
 *   <li>/api/agentes/planificar?presupuesto=40000000 → el agente deliberativo arma un plan</li>
 *   <li>/api/agentes/plan/aprobar → el último plan se vuelve orden de compra</li>
 *   <li>/api/agentes/ordenes/{id}/recibir y /api/agentes/ordenes/{id}/anular</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/agentes")
@RequiereAcceso(Modulo.PRODUCTOS)
@PermiteTokenApi
public class AgentesApi {

    private final AgenteReactivoStock reactivo;
    private final AgenteDeliberativoCompras deliberativo;
    private final CanalAgentes canal;
    private final OrdenCompraService ordenes;

    public AgentesApi(AgenteReactivoStock reactivo, AgenteDeliberativoCompras deliberativo, CanalAgentes canal,
                      OrdenCompraService ordenes) {
        this.reactivo = reactivo;
        this.deliberativo = deliberativo;
        this.canal = canal;
        this.ordenes = ordenes;
    }

    // ------------------------------------------------------------------ CONSULTAR

    @GetMapping("/estado")
    public Map<String, Object> estado() {
        Map<String, Object> estado = new LinkedHashMap<>();
        PlanCompras plan = deliberativo.getUltimoPlan();
        estado.put("alertasActivas", reactivo.alertasActivas().size());
        estado.put("percepciones", reactivo.getPercepciones());
        estado.put("puntosReordenAjustados", reactivo.puntosReorden().size());
        estado.put("microservicio", reactivo.isMicroservicioHabilitado() ? reactivo.getUrlMicroservicio() : "deshabilitado");
        estado.put("ultimoPlanMes", plan == null ? null : plan.mes());
        estado.put("ultimoPlanUnidades", plan == null ? null : plan.unidadesPlan());
        estado.put("ultimoPlanCosto", plan == null ? null : plan.costoPlan());
        estado.put("ordenDelUltimoPlan", deliberativo.getOrdenDelUltimoPlan());
        estado.put("mensajes", canal.historial().size());
        return estado;
    }

    @GetMapping("/alertas")
    public List<AlertaStock> alertas() {
        return reactivo.alertasActivas();
    }

    @GetMapping("/mensajes")
    public List<MensajeAgente> mensajes() {
        return canal.historial();
    }

    /** Último plan; si no hay ninguno, el agente arma uno con el presupuesto indicado o el de por defecto. */
    @GetMapping("/plan")
    public PlanCompras plan(@RequestParam(name = "presupuesto", required = false) Double presupuesto) {
        PlanCompras plan = deliberativo.getUltimoPlan();
        if (plan == null || presupuesto != null) {
            plan = deliberativo.planificar(presupuesto == null ? deliberativo.getPresupuestoPorDefecto() : presupuesto);
        }
        return plan;
    }

    @GetMapping("/ordenes")
    public List<OrdenCompra> ordenes() {
        return ordenes.listar();
    }

    // ------------------------------------------------------------------ EJECUTAR

    @PostMapping("/revisar")
    public Map<String, Object> revisar() {
        int alertas = reactivo.revisarInventario();
        return Map.of("alertasActivas", alertas, "alertas", reactivo.alertasActivas());
    }

    @PostMapping("/planificar")
    public PlanCompras planificar(@RequestParam(name = "presupuesto", required = false) Double presupuesto) {
        return deliberativo.planificar(presupuesto == null ? deliberativo.getPresupuestoPorDefecto() : presupuesto);
    }

    @PostMapping("/plan/aprobar")
    public ResponseEntity<OrdenCompra> aprobar(HttpServletRequest request) {
        int id = deliberativo.aprobarUltimoPlan(usuario(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(ordenes.buscar(id));
    }

    @PostMapping("/ordenes/{id}/recibir")
    public OrdenCompra recibir(@PathVariable("id") int id, HttpServletRequest request) {
        ordenes.recibir(id, usuario(request));
        return ordenes.buscar(id);
    }

    @PostMapping("/ordenes/{id}/anular")
    public OrdenCompra anular(@PathVariable("id") int id, HttpServletRequest request) {
        ordenes.anular(id, usuario(request));
        return ordenes.buscar(id);
    }

    /** Errores de negocio como JSON con código 400. */
    @ExceptionHandler(ReglaNegocioException.class)
    public ResponseEntity<Map<String, String>> error(ReglaNegocioException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    /** Usuario que queda en la auditoría: el de la sesión, o "api-token" si entró con la cabecera X-API-Key. */
    private static String usuario(HttpServletRequest request) {
        HttpSession sesion = request.getSession(false);
        Object actual = sesion == null ? null : sesion.getAttribute(UsuarioSesion.ATRIBUTO);
        return actual instanceof UsuarioSesion u ? u.getUsername() : TokenApi.USUARIO_API;
    }
}
