package com.mycompany.perfumeriayvi.view.binder;

import com.mycompany.perfumeriayvi.seguridad.Modulo;
import com.mycompany.perfumeriayvi.seguridad.RequiereAcceso;
import com.mycompany.perfumeriayvi.seguridad.UsuarioSesion;
import com.mycompany.perfumeriayvi.viewmodel.AgentesViewModel;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Binder (capa View) de la pantalla de agentes de IA. Vista: agentes.jsp.
 * Usa el permiso del módulo PRODUCTOS, porque los agentes trabajan sobre el inventario (RF03).
 */
@Controller
@RequestMapping("/agentes")
@RequiereAcceso(Modulo.PRODUCTOS)
public class AgentesBinder {

    private static final String MENSAJE = "mensaje";
    private static final String ERROR = "error";

    private final ObjectProvider<AgentesViewModel> viewModels;

    public AgentesBinder(ObjectProvider<AgentesViewModel> viewModels) {
        this.viewModels = viewModels;
    }

    @GetMapping
    public String ver(Model model) {
        AgentesViewModel vm = viewModels.getObject();
        vm.cargar();
        vm.aplicarMensajes(model.getAttribute(MENSAJE), model.getAttribute(ERROR));
        model.addAttribute("vm", vm);
        return "agentes";
    }

    /** El agente deliberativo planifica con el presupuesto escrito (POST + CSRF, RNF-S4). */
    @PostMapping("/planificar")
    public String planificar(@RequestParam("presupuesto") double presupuesto, RedirectAttributes redireccion) {
        AgentesViewModel vm = viewModels.getObject();
        if (vm.planificar(presupuesto)) {
            redireccion.addFlashAttribute(MENSAJE, vm.getMensaje());
        } else {
            redireccion.addFlashAttribute(ERROR, vm.getError());
        }
        return "redirect:/agentes";
    }

    /** El usuario aprueba el plan y queda una orden de compra PENDIENTE (POST + CSRF, RNF-S4). */
    @PostMapping("/aprobar")
    public String aprobar(@SessionAttribute(UsuarioSesion.ATRIBUTO) UsuarioSesion usuario,
                          RedirectAttributes redireccion) {
        AgentesViewModel vm = viewModels.getObject();
        if (vm.aprobarPlan(usuario.getUsername())) {
            redireccion.addFlashAttribute(MENSAJE, vm.getMensaje());
            return "redirect:/ordenes";
        }
        redireccion.addFlashAttribute(ERROR, vm.getError());
        return "redirect:/agentes";
    }

    /** El agente reactivo revisa todo el inventario ahora (POST + CSRF, RNF-S4). */
    @PostMapping("/revisar")
    public String revisar(RedirectAttributes redireccion) {
        AgentesViewModel vm = viewModels.getObject();
        if (vm.revisarInventario()) {
            redireccion.addFlashAttribute(MENSAJE, vm.getMensaje());
        } else {
            redireccion.addFlashAttribute(ERROR, vm.getError());
        }
        return "redirect:/agentes";
    }
}
