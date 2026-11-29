package com.mycompany.perfumeriayvi.agentes;

/** Tipos de mensaje que se envían los agentes por el {@link CanalAgentes}. */
public enum TipoMensaje {
    /** Reactivo → Deliberativo: un producto llegó a su punto de reorden o se agotó. */
    SOLICITUD_COMPRA,
    /** Deliberativo → Reactivo: cuántas unidades conviene pedir y por qué. */
    RESPUESTA_COMPRA,
    /** Deliberativo → Reactivo: nuevos puntos de reorden calculados con el pronóstico. */
    AJUSTE_PUNTOS_REORDEN,
    /** Deliberativo → Usuario: terminó un plan de compras. */
    PLAN_GENERADO,
    /** Deliberativo → Usuario: el plan se aprobó y quedó una orden de compra pendiente. */
    ORDEN_COMPRA,
    /** Reactivo → ms-inventario: pide el cálculo de reabastecimiento del microservicio. */
    SOLICITUD_MICROSERVICIO,
    /** ms-inventario → Reactivo: respuesta del microservicio (o aviso de que no respondió). */
    RESPUESTA_MICROSERVICIO
}
