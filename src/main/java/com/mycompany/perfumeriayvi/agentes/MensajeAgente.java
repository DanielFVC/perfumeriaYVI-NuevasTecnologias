package com.mycompany.perfumeriayvi.agentes;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Mensaje que un agente le envía a otro (comunicación entre agentes).
 *
 * @param id         consecutivo del mensaje
 * @param fecha      cuándo se envió
 * @param de         agente que lo envía
 * @param para       agente que lo recibe
 * @param tipo       intención del mensaje
 * @param idProducto producto del que se habla (0 si es general)
 * @param producto   nombre del producto
 * @param cantidad   unidades (por ejemplo, la compra sugerida)
 * @param contenido  explicación en lenguaje natural
 * @param datos      datos adicionales (por ejemplo, id de producto → punto de reorden)
 */
public record MensajeAgente(long id, LocalDateTime fecha, String de, String para, TipoMensaje tipo,
                            int idProducto, String producto, int cantidad, String contenido,
                            Map<Integer, Integer> datos) {

    public MensajeAgente {
        datos = datos == null ? Map.of() : Map.copyOf(datos);
    }
}
