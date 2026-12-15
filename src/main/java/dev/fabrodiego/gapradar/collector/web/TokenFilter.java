package dev.fabrodiego.gapradar.collector.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Exige o header X-Collector-Token (igual a COLLECTOR_TOKEN) em /internal/**. O resto é livre. */
@Component
public class TokenFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Collector-Token";

    private final byte[] esperado;

    public TokenFilter(@Value("${collector.token:}") String token) {
        this.esperado = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String recebido = req.getHeader(HEADER);
        // sem token configurado, nada passa
        if (esperado.length == 0 || recebido == null
                || !MessageDigest.isEqual(esperado, recebido.getBytes(StandardCharsets.UTF_8))) {
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        chain.doFilter(req, res);
    }
}
