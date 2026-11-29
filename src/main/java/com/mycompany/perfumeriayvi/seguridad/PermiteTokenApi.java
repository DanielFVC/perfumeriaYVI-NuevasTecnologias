package com.mycompany.perfumeriayvi.seguridad;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca un controlador REST que, además de la sesión, acepta el token de la cabecera X-API-Key
 * ({@link TokenApi}). Lo revisa el {@link AutorizacionInterceptor}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface PermiteTokenApi {
}
