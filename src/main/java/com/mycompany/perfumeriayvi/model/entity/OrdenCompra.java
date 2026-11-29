package com.mycompany.perfumeriayvi.model.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Orden de compra que nace de un plan aprobado del agente deliberativo.
 * Estados: PENDIENTE (pedida al proveedor) → RECIBIDA (suma el stock) o ANULADA.
 */
public class OrdenCompra {

    public static final String PENDIENTE = "PENDIENTE";
    public static final String RECIBIDA = "RECIBIDA";
    public static final String ANULADA = "ANULADA";

    private int id;
    private LocalDateTime fechaCreacion;
    private String mes;
    private double presupuesto;
    private double costoTotal;
    private int unidades;
    private String estado = PENDIENTE;
    private String origen = "Agente deliberativo";
    private String creadaPor;
    private LocalDateTime fechaCierre;
    private String cerradaPor;
    private List<DetalleOrdenCompra> detalles = new ArrayList<>();

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }
    public String getMes() { return mes; }
    public void setMes(String mes) { this.mes = mes; }
    public double getPresupuesto() { return presupuesto; }
    public void setPresupuesto(double presupuesto) { this.presupuesto = presupuesto; }
    public double getCostoTotal() { return costoTotal; }
    public void setCostoTotal(double costoTotal) { this.costoTotal = costoTotal; }
    public int getUnidades() { return unidades; }
    public void setUnidades(int unidades) { this.unidades = unidades; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }
    public String getCreadaPor() { return creadaPor; }
    public void setCreadaPor(String creadaPor) { this.creadaPor = creadaPor; }
    public LocalDateTime getFechaCierre() { return fechaCierre; }
    public void setFechaCierre(LocalDateTime fechaCierre) { this.fechaCierre = fechaCierre; }
    public String getCerradaPor() { return cerradaPor; }
    public void setCerradaPor(String cerradaPor) { this.cerradaPor = cerradaPor; }
    public List<DetalleOrdenCompra> getDetalles() { return detalles; }
    public void setDetalles(List<DetalleOrdenCompra> detalles) { this.detalles = detalles; }

    public boolean isPendiente() { return PENDIENTE.equals(estado); }
}
