package com.mycompany.perfumeriayvi.view.binder;

import com.mycompany.perfumeriayvi.seguridad.Modulo;
import com.mycompany.perfumeriayvi.seguridad.RequiereAcceso;
import com.mycompany.perfumeriayvi.seguridad.UsuarioSesion;
import com.mycompany.perfumeriayvi.viewmodel.OrdenCompraViewModel;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Binder (capa View) de las órdenes de compra. Vista: ordenes_compra.jsp. Permiso del módulo PRODUCTOS. */
@Controller
@RequestMapping("/ordenes")
@RequiereAcceso(Modulo.PRODUCTOS)
public class OrdenCompraBinder {

    private final ObjectProvider<OrdenCompraViewModel> viewModels;

    public OrdenCompraBinder(ObjectProvider<OrdenCompraViewModel> viewModels) {
        this.viewModels = viewModels;
    }

    @GetMapping
    public String listar(Model model) {
        OrdenCompraViewModel vm = viewModels.getObject();
        vm.cargar();
        vm.aplicarMensajes(model.getAttribute("mensaje"), model.getAttribute("error"));
        model.addAttribute("vm", vm);
        return "ordenes_compra";
    }

    /** Llegó la mercancía: suma el stock (POST + CSRF, RNF-S4). */
    @PostMapping("/recibir")
    public String recibir(@RequestParam("id") int id, @SessionAttribute(UsuarioSesion.ATRIBUTO) UsuarioSesion usuario,
                          RedirectAttributes redireccion) {
        OrdenCompraViewModel vm = viewModels.getObject();
        boolean ok = vm.recibir(id, usuario.getUsername());
        redireccion.addFlashAttribute(ok ? "mensaje" : "error", ok ? vm.getMensaje() : vm.getError());
        return "redirect:/ordenes";
    }

    /** Cancela una orden pendiente (POST + CSRF, RNF-S4). */
    @PostMapping("/anular")
    public String anular(@RequestParam("id") int id, @SessionAttribute(UsuarioSesion.ATRIBUTO) UsuarioSesion usuario,
                         RedirectAttributes redireccion) {
        OrdenCompraViewModel vm = viewModels.getObject();
        boolean ok = vm.anular(id, usuario.getUsername());
        redireccion.addFlashAttribute(ok ? "mensaje" : "error", ok ? vm.getMensaje() : vm.getError());
        return "redirect:/ordenes";
    }
}
