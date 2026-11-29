package com.mycompany.perfumeriayvi.model.entity;

/** Un producto dentro de una orden de compra. */
public class DetalleOrdenCompra {

    private int idProducto;
    private String producto;
    private int cantidad;
    private double precioCompra;
    private double subtotal;
    private String decision;
    private String justificacion;

    public DetalleOrdenCompra() {
    }

    public DetalleOrdenCompra(int idProducto, String producto, int cantidad, double precioCompra,
                              String decision, String justificacion) {
        this.idProducto = idProducto;
        this.producto = producto;
        this.cantidad = cantidad;
        this.precioCompra = precioCompra;
        this.subtotal = cantidad * precioCompra;
        this.decision = decision;
        this.justificacion = justificacion;
    }

    public int getIdProducto() { return idProducto; }
    public void setIdProducto(int idProducto) { this.idProducto = idProducto; }
    public String getProducto() { return producto; }
    public void setProducto(String producto) { this.producto = producto; }
    public int getCantidad() { return cantidad; }
    public void setCantidad(int cantidad) { this.cantidad = cantidad; }
    public double getPrecioCompra() { return precioCompra; }
    public void setPrecioCompra(double precioCompra) { this.precioCompra = precioCompra; }
    public double getSubtotal() { return subtotal; }
    public void setSubtotal(double subtotal) { this.subtotal = subtotal; }
    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }
    public String getJustificacion() { return justificacion; }
    public void setJustificacion(String justificacion) { this.justificacion = justificacion; }
}
