package com.mycompany.perfumeriayvi.agentes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Implementación JDBC de la memoria de los agentes (tablas agente_*). RNF-S5: consultas con parámetros. */
@Repository
public class JdbcAgentesRepository implements AgentesRepository {

    private final JdbcTemplate jdbc;

    public JdbcAgentesRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void guardarMensaje(MensajeAgente m) {
        jdbc.update("""
                INSERT INTO agente_mensaje (id_mensaje, fecha, de, para, tipo, id_producto, producto, cantidad, contenido, datos)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                m.id(), Timestamp.valueOf(m.fecha()), m.de(), m.para(), m.tipo().name(), m.idProducto(), m.producto(),
                m.cantidad(), recortar(m.contenido(), 1000), codificar(m.datos()));
    }

    @Override
    public List<MensajeAgente> ultimosMensajes(int cantidad) {
        return jdbc.query("SELECT * FROM agente_mensaje ORDER BY id_mensaje DESC LIMIT ?",
                (rs, i) -> new MensajeAgente(rs.getLong("id_mensaje"), rs.getTimestamp("fecha").toLocalDateTime(),
                        rs.getString("de"), rs.getString("para"), TipoMensaje.valueOf(rs.getString("tipo")),
                        rs.getInt("id_producto"), rs.getString("producto"), rs.getInt("cantidad"),
                        rs.getString("contenido"), decodificar(rs.getString("datos"))), cantidad);
    }

    @Override
    public long ultimoIdMensaje() {
        Long id = jdbc.queryForObject("SELECT COALESCE(MAX(id_mensaje), 0) FROM agente_mensaje", Long.class);
        return id == null ? 0 : id;
    }

    @Override
    public void guardarAlerta(AlertaStock a) {
        jdbc.update("""
                INSERT INTO agente_alerta (id_producto, producto, nivel, stock, punto_reorden, regla, fecha,
                                           cantidad_sugerida, respuesta, respuesta_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE producto = VALUES(producto), nivel = VALUES(nivel), stock = VALUES(stock),
                    punto_reorden = VALUES(punto_reorden), regla = VALUES(regla), fecha = VALUES(fecha),
                    cantidad_sugerida = VALUES(cantidad_sugerida), respuesta = VALUES(respuesta),
                    respuesta_ms = VALUES(respuesta_ms)""",
                a.getIdProducto(), a.getProducto(), a.getNivel().name(), a.getStock(), a.getPuntoReorden(),
                recortar(a.getRegla(), 200), Timestamp.valueOf(a.getFecha()), a.getCantidadSugerida(),
                recortar(a.getRespuesta(), 1000), recortar(a.getRespuestaMicroservicio(), 500));
    }

    @Override
    public void eliminarAlerta(int idProducto) {
        jdbc.update("DELETE FROM agente_alerta WHERE id_producto = ?", idProducto);
    }

    @Override
    public List<AlertaStock> alertas() {
        return jdbc.query("SELECT * FROM agente_alerta", (rs, i) -> AlertaStock.restaurar(
                rs.getInt("id_producto"), rs.getString("producto"), AlertaStock.Nivel.valueOf(rs.getString("nivel")),
                rs.getInt("stock"), rs.getInt("punto_reorden"), rs.getString("regla"),
                rs.getTimestamp("fecha").toLocalDateTime(), (Integer) rs.getObject("cantidad_sugerida", Integer.class),
                rs.getString("respuesta"), rs.getString("respuesta_ms")));
    }

    @Override
    public void guardarPuntosReorden(Map<Integer, Integer> puntos) {
        Timestamp ahora = Timestamp.valueOf(LocalDateTime.now());
        List<Object[]> filas = new ArrayList<>();
        puntos.forEach((id, punto) -> filas.add(new Object[]{id, punto, ahora}));
        jdbc.batchUpdate("""
                INSERT INTO agente_punto_reorden (id_producto, punto_reorden, actualizado) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE punto_reorden = VALUES(punto_reorden), actualizado = VALUES(actualizado)""",
                filas);
    }

    @Override
    public Map<Integer, Integer> puntosReorden() {
        Map<Integer, Integer> puntos = new HashMap<>();
        jdbc.query("SELECT id_producto, punto_reorden FROM agente_punto_reorden",
                rs -> { puntos.put(rs.getInt("id_producto"), rs.getInt("punto_reorden")); });
        return puntos;
    }

    static String codificar(Map<Integer, Integer> datos) {
        if (datos == null || datos.isEmpty()) {
            return null;
        }
        return datos.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(";"));
    }

    static Map<Integer, Integer> decodificar(String texto) {
        Map<Integer, Integer> datos = new HashMap<>();
        if (texto != null && !texto.isBlank()) {
            for (String par : texto.split(";")) {
                String[] p = par.split("=");
                datos.put(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()));
            }
        }
        return datos;
    }

    private static String recortar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo - 1) + "…";
    }
}
