package com.mycompany.perfumeriayvi.agentes;

import java.time.LocalDateTime;

/** Alerta que levanta el agente reactivo y la respuesta que le dio el agente deliberativo. */
public class AlertaStock {

    /** Nivel de la alerta según la regla que se disparó. */
    public enum Nivel { AGOTADO, STOCK_BAJO }

    private final int idProducto;
    private final String producto;
    private final Nivel nivel;
    private final int stock;
    private final int puntoReorden;
    private final String regla;
    private final LocalDateTime fecha;
    private Integer cantidadSugerida;
    private String respuesta;
    private String respuestaMicroservicio;

    public AlertaStock(int idProducto, String producto, Nivel nivel, int stock, int puntoReorden,
                       String regla, LocalDateTime fecha) {
        this.idProducto = idProducto;
        this.producto = producto;
        this.nivel = nivel;
        this.stock = stock;
        this.puntoReorden = puntoReorden;
        this.regla = regla;
        this.fecha = fecha;
    }

    void responder(int cantidad, String explicacion) {
        this.cantidadSugerida = cantidad;
        this.respuesta = explicacion;
    }

    void responderMicroservicio(String explicacion) {
        this.respuestaMicroservicio = explicacion;
    }

    /** Reconstruye una alerta guardada en la base de datos. */
    public static AlertaStock restaurar(int idProducto, String producto, Nivel nivel, int stock, int puntoReorden,
                                        String regla, LocalDateTime fecha, Integer cantidadSugerida,
                                        String respuesta, String respuestaMicroservicio) {
        AlertaStock a = new AlertaStock(idProducto, producto, nivel, stock, puntoReorden, regla, fecha);
        a.cantidadSugerida = cantidadSugerida;
        a.respuesta = respuesta;
        a.respuestaMicroservicio = respuestaMicroservicio;
        return a;
    }

    public int getIdProducto() { return idProducto; }
    public String getProducto() { return producto; }
    public Nivel getNivel() { return nivel; }
    public int getStock() { return stock; }
    public int getPuntoReorden() { return puntoReorden; }
    public String getRegla() { return regla; }
    public LocalDateTime getFecha() { return fecha; }
    public Integer getCantidadSugerida() { return cantidadSugerida; }
    public String getRespuesta() { return respuesta; }
    public String getRespuestaMicroservicio() { return respuestaMicroservicio; }
    public boolean isAgotado() { return nivel == Nivel.AGOTADO; }
}
