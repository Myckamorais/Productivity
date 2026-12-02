package com.myck.productivity.auth.security;

import com.myck.productivity.auth.service.JwtService;
import com.myck.productivity.auth.service.JwtService.ParsedToken;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Lê o header "Authorization: Bearer ..." e, se o token for válido, autentica a requisição.
 * Não é um @Component de propósito: é criado dentro da SecurityConfig para rodar só na cadeia
 * do Spring Security (como bean, o Spring Boot também o registraria como filtro do servlet).
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final PasswordChangeTokenCheck passwordChangeCheck;

    public JwtAuthenticationFilter(JwtService jwtService, PasswordChangeTokenCheck passwordChangeCheck) {
        this.jwtService = jwtService;
        this.passwordChangeCheck = passwordChangeCheck;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            try {
                ParsedToken token = jwtService.parseToken(header.substring(BEARER_PREFIX.length()).trim());
                // Token de antes da última troca de senha: tratado como inválido (401 nas rotas protegidas)
                if (!passwordChangeCheck.isCurrent(token)) {
                    throw new JwtException("Token emitido antes da última troca de senha.");
                }
                AuthenticatedUser user = token.user();
                // Sem autoridades: ainda não há perfis. O construtor de 3 argumentos já marca como autenticado
                var authentication = new UsernamePasswordAuthenticationToken(user, null, List.of());
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (JwtException | IllegalArgumentException e) {
                // Token inválido ou expirado: segue sem autenticar. Rota pública continua acessível
                // e rota protegida cai no entry point, que responde 401.
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
