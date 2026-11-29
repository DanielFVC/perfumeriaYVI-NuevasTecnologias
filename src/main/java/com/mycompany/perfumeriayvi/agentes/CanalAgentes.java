package com.mycompany.perfumeriayvi.agentes;

import com.mycompany.perfumeriayvi.monitoreo.MetricasAgentes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Canal de comunicación entre agentes (paso de mensajes).
 *
 * Un agente no llama directamente al otro: deja un {@link MensajeAgente} en el canal y el canal
 * se lo entrega al destinatario (cada agente escucha los mensajes que van para él).
 * Cada mensaje se guarda en la tabla agente_mensaje, así la conversación no se pierde al reiniciar.
 */
@Component
public class CanalAgentes {

    public static final String REACTIVO = "Agente reactivo de stock";
    public static final String DELIBERATIVO = "Agente deliberativo de compras";
    public static final String MS_INVENTARIO = "Microservicio ms-inventario";
    public static final String USUARIO = "Usuario";

    private static final Logger LOG = LoggerFactory.getLogger(CanalAgentes.class);
    private static final int MAXIMO_HISTORIAL = 300;

    private final ApplicationEventPublisher publicador;
    private final Clock reloj;
    private final AgentesRepository memoria;
    private final MetricasAgentes metricas;
    private final AtomicLong consecutivo = new AtomicLong();
    private final Deque<MensajeAgente> historial = new ArrayDeque<>();

    public CanalAgentes(ApplicationEventPublisher publicador, Clock reloj, AgentesRepository memoria,
                        MetricasAgentes metricas) {
        this.publicador = publicador;
        this.reloj = reloj;
        this.memoria = memoria;
        this.metricas = metricas;
    }

    /** Al arrancar recupera la conversación guardada en la base de datos. */
    @EventListener(ApplicationReadyEvent.class)
    public void recuperarHistorial() {
        try {
            List<MensajeAgente> guardados = memoria.ultimosMensajes(MAXIMO_HISTORIAL);
            synchronized (historial) {
                historial.clear();
                historial.addAll(guardados);
            }
            consecutivo.set(Math.max(consecutivo.get(), memoria.ultimoIdMensaje()));
            LOG.info("Canal de agentes: {} mensajes recuperados de la base de datos", guardados.size());
        } catch (RuntimeException e) {
            LOG.warn("No se pudo recuperar la conversación de los agentes: {}", e.getMessage());
        }
    }

    /** Envía un mensaje, lo guarda y se lo entrega al agente destinatario. */
    public MensajeAgente enviar(String de, String para, TipoMensaje tipo, int idProducto, String producto,
                                int cantidad, String contenido, Map<Integer, Integer> datos) {
        MensajeAgente mensaje = new MensajeAgente(consecutivo.incrementAndGet(), LocalDateTime.now(reloj),
                de, para, tipo, idProducto, producto, cantidad, contenido, datos);
        synchronized (historial) {
            historial.addFirst(mensaje);
            while (historial.size() > MAXIMO_HISTORIAL) {
                historial.removeLast();
            }
        }
        try {
            memoria.guardarMensaje(mensaje);
        } catch (RuntimeException e) {
            LOG.warn("No se pudo guardar el mensaje {} de los agentes: {}", mensaje.id(), e.getMessage());
        }
        metricas.mensajeEnviado(tipo.name());
        LOG.info("[{} -> {}] {} {}: {}", de, para, tipo, producto == null ? "" : producto, contenido);
        publicador.publishEvent(mensaje);
        return mensaje;
    }

    /** Conversación entre agentes, del mensaje más reciente al más antiguo. */
    public List<MensajeAgente> historial() {
        synchronized (historial) {
            return new ArrayList<>(historial);
        }
    }
}
