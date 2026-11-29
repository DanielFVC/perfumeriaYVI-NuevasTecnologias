package com.mycompany.perfumeriayvi.seguridad;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Acceso a la API de agentes con token, para que otro sistema (por ejemplo un microservicio o
 * Postman) la use sin iniciar sesión en el navegador.
 *
 * El token se configura con la variable de entorno AGENTES_API_TOKEN (propiedad agentes.api.token)
 * y se envía en la cabecera {@value #CABECERA}. Si está vacío, el acceso con token queda apagado y
 * la API solo funciona con sesión iniciada. Mínimo 16 caracteres (RNF-S1).
 */
@Component
public class TokenApi {

    public static final String CABECERA = "X-API-Key";
    public static final String USUARIO_API = "api-token";
    static final int LONGITUD_MINIMA = 16;

    private final byte[] token;

    public TokenApi(@Value("${agentes.api.token:}") String token) {
        this.token = token == null || token.trim().length() < LONGITUD_MINIMA
                ? null : token.trim().getBytes(StandardCharsets.UTF_8);
    }

    public boolean isHabilitado() {
        return token != null;
    }

    /** true si la petición trae el token correcto (comparación en tiempo constante). */
    public boolean valido(HttpServletRequest request) {
        if (token == null) {
            return false;
        }
        String recibido = request.getHeader(CABECERA);
        return recibido != null && MessageDigest.isEqual(token, recibido.trim().getBytes(StandardCharsets.UTF_8));
    }
}
