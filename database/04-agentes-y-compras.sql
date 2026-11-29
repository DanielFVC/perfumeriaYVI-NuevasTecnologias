-- =====================================================================
--  PERFUMERÍA YVI - TABLAS DE LOS AGENTES DE IA Y ÓRDENES DE COMPRA
--
--  1. agente_mensaje        conversación entre los agentes (ya no se pierde al reiniciar)
--  2. agente_alerta         alertas activas del agente reactivo
--  3. agente_punto_reorden  puntos de reorden que el agente deliberativo le ajusta al reactivo
--  4. orden_compra          plan de compras aprobado (PENDIENTE → RECIBIDA o ANULADA)
--  5. detalle_orden_compra  productos y cantidades de cada orden
--
--  En Docker se carga solo al crear la base (docker-entrypoint-initdb.d/04).
--  Para agregarlo a una base que ya existe (no borra nada):
--    docker exec -i perfumeria-db mysql -uroot -pCambieEstaClaveRoot2026* < database\04-agentes-y-compras.sql
-- =====================================================================

SET NAMES utf8mb4;
SET time_zone = '-05:00';
USE perfumeriayvi_v2;

CREATE TABLE IF NOT EXISTS agente_mensaje (
  id_mensaje  BIGINT        NOT NULL,
  fecha       DATETIME      NOT NULL,
  de          VARCHAR(60)   NOT NULL,
  para        VARCHAR(60)   NOT NULL,
  tipo        VARCHAR(30)   NOT NULL,
  id_producto INT           NOT NULL DEFAULT 0,
  producto    VARCHAR(100)  NULL,
  cantidad    INT           NOT NULL DEFAULT 0,
  contenido   VARCHAR(1000) NOT NULL,
  datos       TEXT          NULL COMMENT 'id_producto=valor;id_producto=valor',
  PRIMARY KEY (id_mensaje),
  INDEX ix_agente_mensaje_fecha (fecha)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS agente_alerta (
  id_producto       INT           NOT NULL,
  producto          VARCHAR(100)  NOT NULL,
  nivel             VARCHAR(15)   NOT NULL,
  stock             INT           NOT NULL,
  punto_reorden     INT           NOT NULL,
  regla             VARCHAR(200)  NOT NULL,
  fecha             DATETIME      NOT NULL,
  cantidad_sugerida INT           NULL,
  respuesta         VARCHAR(1000) NULL,
  respuesta_ms      VARCHAR(500)  NULL COMMENT 'Respuesta del microservicio ms-inventario',
  PRIMARY KEY (id_producto),
  CONSTRAINT fk_alerta_producto FOREIGN KEY (id_producto)
      REFERENCES producto (id_producto) ON UPDATE CASCADE ON DELETE CASCADE,
  CONSTRAINT ck_alerta_nivel CHECK (nivel IN ('AGOTADO','STOCK_BAJO'))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS agente_punto_reorden (
  id_producto   INT      NOT NULL,
  punto_reorden INT      NOT NULL,
  actualizado   DATETIME NOT NULL,
  PRIMARY KEY (id_producto),
  CONSTRAINT fk_punto_producto FOREIGN KEY (id_producto)
      REFERENCES producto (id_producto) ON UPDATE CASCADE ON DELETE CASCADE,
  CONSTRAINT ck_punto_reorden CHECK (punto_reorden >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS orden_compra (
  id_orden        INT           NOT NULL AUTO_INCREMENT,
  fecha_creacion  DATETIME      NOT NULL,
  mes             CHAR(7)       NOT NULL COMMENT 'Mes planificado aaaa-mm',
  presupuesto     DECIMAL(14,2) NOT NULL,
  costo_total     DECIMAL(14,2) NOT NULL,
  unidades        INT           NOT NULL,
  estado          VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',
  origen          VARCHAR(40)   NOT NULL DEFAULT 'Agente deliberativo',
  creada_por      VARCHAR(60)   NOT NULL,
  fecha_cierre    DATETIME      NULL,
  cerrada_por     VARCHAR(60)   NULL,
  PRIMARY KEY (id_orden),
  INDEX ix_orden_estado (estado),
  CONSTRAINT ck_orden_estado CHECK (estado IN ('PENDIENTE','RECIBIDA','ANULADA')),
  CONSTRAINT ck_orden_valores CHECK (presupuesto > 0 AND costo_total >= 0 AND unidades > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS detalle_orden_compra (
  id_detalle     INT           NOT NULL AUTO_INCREMENT,
  id_orden       INT           NOT NULL,
  id_producto    INT           NOT NULL,
  cantidad       INT           NOT NULL,
  precio_compra  DECIMAL(12,2) NOT NULL,
  subtotal       DECIMAL(14,2) NOT NULL,
  decision       VARCHAR(20)   NOT NULL,
  justificacion  VARCHAR(1000) NULL,
  PRIMARY KEY (id_detalle),
  CONSTRAINT uq_detalle_orden_producto UNIQUE (id_orden, id_producto),
  CONSTRAINT fk_detalle_orden FOREIGN KEY (id_orden)
      REFERENCES orden_compra (id_orden) ON UPDATE CASCADE ON DELETE RESTRICT,
  CONSTRAINT fk_detalle_orden_producto FOREIGN KEY (id_producto)
      REFERENCES producto (id_producto) ON UPDATE CASCADE ON DELETE RESTRICT,
  CONSTRAINT ck_detalle_orden_cantidad CHECK (cantidad > 0)
) ENGINE=InnoDB;

-- Auditoría (RNF-S7): quién creó, recibió o anuló cada orden
DROP TRIGGER IF EXISTS trg_insert_orden_compra;
DROP TRIGGER IF EXISTS trg_update_orden_compra;
DELIMITER $$
CREATE TRIGGER trg_insert_orden_compra AFTER INSERT ON orden_compra FOR EACH ROW BEGIN
    INSERT INTO auditoria_ventas (tabla_afectada, operacion, id_registro, usuario, fecha, detalle)
    VALUES ('orden_compra', 'INSERT', NEW.id_orden, COALESCE(@app_user, NEW.creada_por), NOW(),
        CONCAT('Orden de compra -> Mes: ', NEW.mes, ', Unidades: ', NEW.unidades, ', Costo: ', NEW.costo_total,
               ', Presupuesto: ', NEW.presupuesto, ', Origen: ', NEW.origen));
END$$
CREATE TRIGGER trg_update_orden_compra AFTER UPDATE ON orden_compra FOR EACH ROW BEGIN
    INSERT INTO auditoria_ventas (tabla_afectada, operacion, id_registro, usuario, fecha, detalle)
    VALUES ('orden_compra', 'UPDATE', NEW.id_orden, COALESCE(@app_user, NEW.cerrada_por, 'Sistema'), NOW(),
        CONCAT('Estado: ', OLD.estado, ' -> ', NEW.estado));
END$$
DELIMITER ;

-- RNF-S8: permisos mínimos para el usuario de la aplicación (solo a los usuarios que existan:
-- 'perfumeria_app'@'%' en Docker; 'localhost' y '127.0.0.1' en XAMPP)
DROP PROCEDURE IF EXISTS tmp_permisos_agentes;
DELIMITER $$
CREATE PROCEDURE tmp_permisos_agentes()
BEGIN
    IF EXISTS (SELECT 1 FROM mysql.user WHERE User = 'perfumeria_app' AND Host = '%') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_mensaje       TO 'perfumeria_app'@'%';
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_alerta        TO 'perfumeria_app'@'%';
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_punto_reorden TO 'perfumeria_app'@'%';
        GRANT SELECT, INSERT, UPDATE         ON perfumeriayvi_v2.orden_compra         TO 'perfumeria_app'@'%';
        GRANT SELECT, INSERT                 ON perfumeriayvi_v2.detalle_orden_compra TO 'perfumeria_app'@'%';
    END IF;
    IF EXISTS (SELECT 1 FROM mysql.user WHERE User = 'perfumeria_app' AND Host = 'localhost') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_mensaje       TO 'perfumeria_app'@'localhost';
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_alerta        TO 'perfumeria_app'@'localhost';
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_punto_reorden TO 'perfumeria_app'@'localhost';
        GRANT SELECT, INSERT, UPDATE         ON perfumeriayvi_v2.orden_compra         TO 'perfumeria_app'@'localhost';
        GRANT SELECT, INSERT                 ON perfumeriayvi_v2.detalle_orden_compra TO 'perfumeria_app'@'localhost';
    END IF;
    IF EXISTS (SELECT 1 FROM mysql.user WHERE User = 'perfumeria_app' AND Host = '127.0.0.1') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_mensaje       TO 'perfumeria_app'@'127.0.0.1';
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_alerta        TO 'perfumeria_app'@'127.0.0.1';
        GRANT SELECT, INSERT, UPDATE, DELETE ON perfumeriayvi_v2.agente_punto_reorden TO 'perfumeria_app'@'127.0.0.1';
        GRANT SELECT, INSERT, UPDATE         ON perfumeriayvi_v2.orden_compra         TO 'perfumeria_app'@'127.0.0.1';
        GRANT SELECT, INSERT                 ON perfumeriayvi_v2.detalle_orden_compra TO 'perfumeria_app'@'127.0.0.1';
    END IF;
    IF EXISTS (SELECT 1 FROM mysql.user WHERE User = 'perfumeria_lectura' AND Host = 'localhost') THEN
        GRANT SELECT ON perfumeriayvi_v2.* TO 'perfumeria_lectura'@'localhost';
    END IF;
END$$
DELIMITER ;
CALL tmp_permisos_agentes();
DROP PROCEDURE tmp_permisos_agentes;
FLUSH PRIVILEGES;
