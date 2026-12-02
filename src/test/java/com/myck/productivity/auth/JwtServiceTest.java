package com.myck.productivity.auth;

import com.myck.productivity.auth.security.AuthenticatedUser;
import com.myck.productivity.auth.service.JwtService;
import com.myck.productivity.config.JwtProperties;
import com.myck.productivity.user.UserFactory;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SEGREDO = "segredo-de-teste-com-mais-de-32-caracteres";
    private static final String OUTRO_SEGREDO = "outro-segredo-totalmente-diferente-123456";

    private final JwtService jwtService = new JwtService(new JwtProperties(SEGREDO, 60), Clock.systemUTC());

    @Test
    void deveGerarTokenEExtrairOUsuarioDele() {
        // Given
        var usuario = UserFactory.comId(42L);

        // When
        String token = jwtService.generateToken(usuario);
        AuthenticatedUser autenticado = jwtService.parse(token);

        // Then
        assertThat(autenticado.id()).isEqualTo(42L);
        assertThat(autenticado.email()).isEqualTo("ana@exemplo.com");
    }

    @Test
    void deveInformarQuandoOTokenFoiEmitidoComPrecisaoDeSegundos() {
        // Given: relógio fixo com milissegundos; o JWT guarda o "emitido em" (iat) só em segundos
        JwtService comRelogioFixo = new JwtService(new JwtProperties(SEGREDO, 60),
                Clock.fixed(Instant.parse("2026-12-02T12:00:00.750Z"), ZoneOffset.UTC));

        // When
        JwtService.ParsedToken lido = comRelogioFixo.parseToken(comRelogioFixo.generateToken(UserFactory.comId(42L)));

        // Then
        assertThat(lido.issuedAt()).isEqualTo(Instant.parse("2026-12-02T12:00:00Z"));
        assertThat(lido.user().id()).isEqualTo(42L);
    }

    @Test
    void deveRejeitarTokenSemDataDeEmissao() {
        // Token assinado com o segredo certo, mas sem iat: não dá para saber se é anterior a uma troca de senha
        String semEmissao = Jwts.builder().subject("42")
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(SEGREDO.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThatThrownBy(() -> jwtService.parse(semEmissao)).isInstanceOf(JwtException.class);
    }

    @Test
    void deveInformarAValidadeEmSegundos() {
        assertThat(jwtService.expiresInSeconds()).isEqualTo(3600);
    }

    @Test
    void deveRejeitarTokenAssinadoComOutroSegredo() {
        // Given: token legítimo, mas assinado por quem não conhece o segredo da aplicação
        JwtService falsificador = new JwtService(new JwtProperties(OUTRO_SEGREDO, 60), Clock.systemUTC());
        String tokenFalso = falsificador.generateToken(UserFactory.comId(1L));

        // When / Then
        assertThatThrownBy(() -> jwtService.parse(tokenFalso)).isInstanceOf(JwtException.class);
    }

    @Test
    void deveRejeitarTokenExpirado() {
        // Given: token emitido há 2 horas, com validade de 1 hora
        Clock duasHorasAtras = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String tokenAntigo = new JwtService(new JwtProperties(SEGREDO, 60), duasHorasAtras)
                .generateToken(UserFactory.comId(1L));

        // When / Then
        assertThatThrownBy(() -> jwtService.parse(tokenAntigo)).isInstanceOf(JwtException.class);
    }

    @Test
    void deveRejeitarTokenComPayloadAdulterado() {
        // Given: cabeçalho e assinatura do token do usuário 1 com o payload do usuário 2
        String[] doUsuario1 = jwtService.generateToken(UserFactory.comId(1L)).split("\\.");
        String[] doUsuario2 = jwtService.generateToken(UserFactory.comId(2L)).split("\\.");
        String adulterado = doUsuario1[0] + "." + doUsuario2[1] + "." + doUsuario1[2];

        // When / Then
        assertThatThrownBy(() -> jwtService.parse(adulterado)).isInstanceOf(JwtException.class);
    }

    @Test
    void deveRejeitarTokenMalformado() {
        assertThatThrownBy(() -> jwtService.parse("isto-nao-e-um-jwt")).isInstanceOf(JwtException.class);
    }

    @Test
    void deveRejeitarTokenVazio() {
        assertThatThrownBy(() -> jwtService.parse("")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deveRejeitarTokenComAssinaturaValidaMasSubjectQueNaoEUmId() {
        // Given: assinado com o segredo certo, mas o subject não é numérico (não foi emitido por esta API)
        String token = Jwts.builder()
                .subject("ana@exemplo.com")
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(5))))
                .signWith(Keys.hmacShaKeyFor(SEGREDO.getBytes(StandardCharsets.UTF_8)))
                .compact();

        // When / Then: vira JwtException (401), e não um NumberFormatException que daria 500
        assertThatThrownBy(() -> jwtService.parse(token))
                .isInstanceOf(JwtException.class)
                .hasMessageContaining("Subject");
    }

    @Test
    void deveRecusarSubirSemSegredo() {
        assertThatThrownBy(() -> new JwtService(new JwtProperties(null, 60), Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void deveRecusarSubirComSegredoCurto() {
        assertThatThrownBy(() -> new JwtService(new JwtProperties("curto", 60), Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }
}
