package com.mycompany.perfumeriayvi.agentes;

import java.util.List;
import java.util.Map;

/**
 * Memoria persistente de los agentes: lo que hacen queda en la base de datos y no se pierde
 * al reiniciar la aplicación o Docker.
 */
public interface AgentesRepository {

    void guardarMensaje(MensajeAgente mensaje);

    /** Últimos mensajes, del más reciente al más antiguo. */
    List<MensajeAgente> ultimosMensajes(int cantidad);

    long ultimoIdMensaje();

    void guardarAlerta(AlertaStock alerta);

    void eliminarAlerta(int idProducto);

    List<AlertaStock> alertas();

    void guardarPuntosReorden(Map<Integer, Integer> puntos);

    Map<Integer, Integer> puntosReorden();
}
