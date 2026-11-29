package com.mycompany.perfumeriayvi.agentes;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Activa las tareas programadas de los agentes: el agente reactivo revisa el inventario cada
 * 10 minutos y el agente deliberativo arma el plan todos los días a las 6:00 a. m.
 */
@Configuration
@EnableScheduling
public class AgentesConfig {
}
