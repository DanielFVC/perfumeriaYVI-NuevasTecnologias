package com.mycompany.perfumeriayvi.model.repository;

import com.mycompany.perfumeriayvi.model.entity.DetalleOrdenCompra;
import com.mycompany.perfumeriayvi.model.entity.OrdenCompra;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Implementación JDBC de las órdenes de compra. RNF-S5: consultas con parámetros. */
@Repository
public class JdbcOrdenCompraRepository extends RepositorioBase implements OrdenCompraRepository {

    private static final RowMapper<OrdenCompra> MAPPER = (rs, i) -> {
        OrdenCompra o = new OrdenCompra();
        o.setId(rs.getInt("id_orden"));
        o.setFechaCreacion(rs.getTimestamp("fecha_creacion").toLocalDateTime());
        o.setMes(rs.getString("mes"));
        o.setPresupuesto(rs.getDouble("presupuesto"));
        o.setCostoTotal(rs.getDouble("costo_total"));
        o.setUnidades(rs.getInt("unidades"));
        o.setEstado(rs.getString("estado"));
        o.setOrigen(rs.getString("origen"));
        o.setCreadaPor(rs.getString("creada_por"));
        Timestamp cierre = rs.getTimestamp("fecha_cierre");
        o.setFechaCierre(cierre == null ? null : cierre.toLocalDateTime());
        o.setCerradaPor(rs.getString("cerrada_por"));
        return o;
    };

    private static final RowMapper<DetalleOrdenCompra> MAPPER_DETALLE = (rs, i) -> {
        DetalleOrdenCompra d = new DetalleOrdenCompra();
        d.setIdProducto(rs.getInt("id_producto"));
        d.setProducto(rs.getString("producto"));
        d.setCantidad(rs.getInt("cantidad"));
        d.setPrecioCompra(rs.getDouble("precio_compra"));
        d.setSubtotal(rs.getDouble("subtotal"));
        d.setDecision(rs.getString("decision"));
        d.setJustificacion(rs.getString("justificacion"));
        return d;
    };

    public JdbcOrdenCompraRepository(JdbcTemplate jdbc) {
        super(jdbc);
    }

    @Override
    @Transactional
    public int crear(OrdenCompra o, String usuario) {
        registrarUsuarioAuditoria(usuario);
        KeyHolder llave = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO orden_compra (fecha_creacion, mes, presupuesto, costo_total, unidades, estado, origen, creada_por)
                    VALUES (?, ?, ?, ?, ?, 'PENDIENTE', ?, ?)""", Statement.RETURN_GENERATED_KEYS);
            ps.setTimestamp(1, Timestamp.valueOf(o.getFechaCreacion()));
            ps.setString(2, o.getMes());
            ps.setDouble(3, o.getPresupuesto());
            ps.setDouble(4, o.getCostoTotal());
            ps.setInt(5, o.getUnidades());
            ps.setString(6, o.getOrigen());
            ps.setString(7, usuario);
            return ps;
        }, llave);
        int id = llave.getKey().intValue();
        for (DetalleOrdenCompra d : o.getDetalles()) {
            jdbc.update("""
                    INSERT INTO detalle_orden_compra (id_orden, id_producto, cantidad, precio_compra, subtotal, decision, justificacion)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    id, d.getIdProducto(), d.getCantidad(), d.getPrecioCompra(), d.getSubtotal(), d.getDecision(),
                    recortar(d.getJustificacion(), 1000));
        }
        return id;
    }

    @Override
    public List<OrdenCompra> listar() {
        List<OrdenCompra> ordenes = jdbc.query("SELECT * FROM orden_compra ORDER BY id_orden DESC", MAPPER);
        ordenes.forEach(o -> o.setDetalles(detalles(o.getId())));
        return ordenes;
    }

    @Override
    public Optional<OrdenCompra> buscarPorId(int id) {
        Optional<OrdenCompra> orden = jdbc.query("SELECT * FROM orden_compra WHERE id_orden = ?", MAPPER, id)
                .stream().findFirst();
        orden.ifPresent(o -> o.setDetalles(detalles(id)));
        return orden;
    }

    private List<DetalleOrdenCompra> detalles(int idOrden) {
        return jdbc.query("""
                SELECT d.*, p.nombre AS producto
                FROM detalle_orden_compra d JOIN producto p ON p.id_producto = d.id_producto
                WHERE d.id_orden = ? ORDER BY d.id_detalle""", MAPPER_DETALLE, idOrden);
    }

    @Override
    @Transactional
    public boolean cerrar(int id, String nuevoEstado, String usuario) {
        registrarUsuarioAuditoria(usuario);
        return jdbc.update("""
                UPDATE orden_compra SET estado = ?, fecha_cierre = NOW(), cerrada_por = ?
                WHERE id_orden = ? AND estado = 'PENDIENTE'""", nuevoEstado, usuario, id) == 1;
    }

    @Override
    @Transactional
    public void sumarStock(int idProducto, int cantidad, String usuario) {
        registrarUsuarioAuditoria(usuario);
        jdbc.update("UPDATE producto SET stock = stock + ? WHERE id_producto = ?", cantidad, idProducto);
    }

    @Override
    public Map<Integer, Integer> unidadesEnCamino() {
        Map<Integer, Integer> enCamino = new HashMap<>();
        jdbc.query("""
                SELECT d.id_producto, SUM(d.cantidad) AS unidades
                FROM detalle_orden_compra d JOIN orden_compra o ON o.id_orden = d.id_orden
                WHERE o.estado = 'PENDIENTE' GROUP BY d.id_producto""",
                rs -> { enCamino.put(rs.getInt("id_producto"), rs.getInt("unidades")); });
        return enCamino;
    }

    private static String recortar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo - 1) + "…";
    }
}
