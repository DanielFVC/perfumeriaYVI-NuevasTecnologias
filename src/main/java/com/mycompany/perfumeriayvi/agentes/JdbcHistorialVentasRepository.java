package com.mycompany.perfumeriayvi.agentes;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.YearMonth;
import java.util.List;

/** Consulta de solo lectura: suma las unidades de detalle_venta por producto y mes. */
@Repository
public class JdbcHistorialVentasRepository implements HistorialVentasRepository {

    private final JdbcTemplate jdbc;

    public JdbcHistorialVentasRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<VentaMensual> ventasMensuales() {
        return jdbc.query("""
                SELECT dv.id_producto, YEAR(v.fecha) AS anio, MONTH(v.fecha) AS mes, SUM(dv.cantidad) AS unidades
                FROM detalle_venta dv
                JOIN venta v ON v.id_venta = dv.id_venta
                GROUP BY dv.id_producto, YEAR(v.fecha), MONTH(v.fecha)
                """,
                (rs, i) -> new VentaMensual(rs.getInt("id_producto"),
                        YearMonth.of(rs.getInt("anio"), rs.getInt("mes")), rs.getInt("unidades")));
    }

    @Override
    public double ventasDiariasRecientes(int idProducto, int dias) {
        Double unidades = jdbc.queryForObject("""
                SELECT COALESCE(SUM(dv.cantidad), 0)
                FROM detalle_venta dv
                JOIN venta v ON v.id_venta = dv.id_venta
                WHERE dv.id_producto = ?
                  AND v.fecha > (SELECT MAX(fecha) FROM venta) - INTERVAL ? DAY
                """, Double.class, idProducto, dias);
        return unidades == null ? 0 : unidades / dias;
    }
}
