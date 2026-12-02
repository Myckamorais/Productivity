package com.myck.productivity.auth;

import com.myck.productivity.auth.dto.AuthResponse;
import com.myck.productivity.common.ResourceNotFoundException;
import com.myck.productivity.common.FieldValidationException;
import com.myck.productivity.auth.dto.ChangePasswordRequest;
import com.myck.productivity.auth.dto.LoginRequest;
import com.myck.productivity.auth.dto.RegisterRequest;
import com.myck.productivity.auth.service.AuthService;
import com.myck.productivity.auth.service.JwtService;
import com.myck.productivity.auth.repository.PasswordResetTokenRepository;
import com.myck.productivity.auth.security.AuthRateLimiter;
import com.myck.productivity.common.BusinessException;
import com.myck.productivity.common.TooManyRequestsException;
import com.myck.productivity.user.UserFactory;
import com.myck.productivity.user.dto.UserResponse;
import com.myck.productivity.user.entity.User;
import com.myck.productivity.user.mapper.UserMapper;
import com.myck.productivity.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant AGORA = Instant.parse("2026-12-02T12:00:00.750Z");

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private AuthRateLimiter rateLimiter;
    @Mock
    private PasswordResetTokenRepository resetTokenRepository;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtService, new UserMapper(), rateLimiter,
                resetTokenRepository, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    // ---------- register ----------

    @Test
    void deveCadastrarUsuarioComEmailNormalizadoESenhaCriptografada() {
        // Given
        when(userRepository.existsByEmail("ana@exemplo.com")).thenReturn(false);
        when(passwordEncoder.encode("senha-segura-123")).thenReturn("hash-bcrypt");

        // When
        UserResponse resposta = authService.register(
                new RegisterRequest("  Ana Souza ", "  Ana@Exemplo.COM ", "senha-segura-123", null));

        // Then
        ArgumentCaptor<User> salvo = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(salvo.capture());
        assertThat(salvo.getValue().getName()).isEqualTo("Ana Souza");
        assertThat(salvo.getValue().getEmail()).isEqualTo("ana@exemplo.com");
        assertThat(salvo.getValue().getPasswordHash()).isEqualTo("hash-bcrypt");
        assertThat(resposta.email()).isEqualTo("ana@exemplo.com");
    }

    @Test
    void deveCadastrarComOFusoPadraoQuandoNaoInformado() {
        // Given
        when(userRepository.existsByEmail("ana@exemplo.com")).thenReturn(false);

        // When
        UserResponse resposta = authService.register(new RegisterRequest("Ana", "ana@exemplo.com", "senha-segura-123", null));

        // Then
        assertThat(resposta.timeZone()).isEqualTo("America/Sao_Paulo");
        assertThat(resposta.dailyFocusGoalMinutes()).isNull();
    }

    @Test
    void deveCadastrarComOFusoInformado() {
        // Given
        when(userRepository.existsByEmail("ana@exemplo.com")).thenReturn(false);

        // When
        UserResponse resposta = authService.register(
                new RegisterRequest("Ana", "ana@exemplo.com", "senha-segura-123", "Europe/Lisbon"));

        // Then
        ArgumentCaptor<User> salvo = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(salvo.capture());
        assertThat(salvo.getValue().getTimeZone()).isEqualTo("Europe/Lisbon");
        assertThat(resposta.timeZone()).isEqualTo("Europe/Lisbon");
    }

    @Test
    void deveRecusarCadastroQuandoEmailJaExiste() {
        // Given
        when(userRepository.existsByEmail("ana@exemplo.com")).thenReturn(true);

        // When / Then
        assertThatThrownBy(() -> authService.register(new RegisterRequest("Ana", "ana@exemplo.com", "senha-segura-123", null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void deveRecusarCadastroQuandoOBancoRejeitaEmailDuplicadoPorConcorrencia() {
        // Given: o existsByEmail não viu o outro cadastro, mas o índice único do banco barrou o INSERT
        when(userRepository.existsByEmail("ana@exemplo.com")).thenReturn(false);
        when(passwordEncoder.encode("senha-segura-123")).thenReturn("hash");
        when(userRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_users_email"));

        // When / Then
        assertThatThrownBy(() -> authService.register(new RegisterRequest("Ana", "ana@exemplo.com", "senha-segura-123", null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    // ---------- login ----------

    @Test
    void deveRetornarTokenQuandoAsCredenciaisSaoValidas() {
        // Given
        User usuario = UserFactory.comId(7L);
        when(userRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("senha-segura-123", usuario.getPasswordHash())).thenReturn(true);
        when(jwtService.generateToken(usuario)).thenReturn("jwt-gerado");
        when(jwtService.expiresInSeconds()).thenReturn(3600L);

        // When
        AuthResponse resposta = authService.login(new LoginRequest("  ANA@exemplo.com", "senha-segura-123"));

        // Then
        assertThat(resposta.accessToken()).isEqualTo("jwt-gerado");
        assertThat(resposta.tokenType()).isEqualTo("Bearer");
        assertThat(resposta.expiresInSeconds()).isEqualTo(3600L);
    }

    @Test
    void deveRecusarLoginComSenhaErrada() {
        // Given
        User usuario = UserFactory.comId(7L);
        when(userRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("errada", usuario.getPasswordHash())).thenReturn(false);

        // When / Then
        assertThatThrownBy(() -> authService.login(new LoginRequest("ana@exemplo.com", "errada")))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.getMessage()).isEqualTo("E-mail ou senha inválidos.");
                });
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void deveRecusarLoginComEmailInexistenteComAMesmaMensagemDaSenhaErrada() {
        // Given
        when(userRepository.findByEmail("ninguem@exemplo.com")).thenReturn(Optional.empty());

        // When / Then: mesma mensagem, para não revelar quais e-mails existem
        assertThatThrownBy(() -> authService.login(new LoginRequest("ninguem@exemplo.com", "qualquer")))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(e.getMessage()).isEqualTo("E-mail ou senha inválidos.");
                });
    }

    @Test
    void deveConferirASenhaContraUmHashFalsoQuandoOEmailNaoExisteParaOTempoNaoRevelarNada() {
        // Given: e-mail inexistente; o "hash falso" tem o mesmo custo de BCrypt dos reais
        when(userRepository.findByEmail("ninguem@exemplo.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("hash-falso");

        // When
        assertThatThrownBy(() -> authService.login(new LoginRequest("ninguem@exemplo.com", "qualquer")))
                .isInstanceOf(BusinessException.class);

        // Then: o BCrypt rodou do mesmo jeito que rodaria para um e-mail cadastrado
        verify(passwordEncoder).matches("qualquer", "hash-falso");
    }

    @Test
    void naoDeveAceitarLoginDeEmailInexistenteMesmoQueOHashFalsoConfira() {
        // Given: cenário impossível na prática (senha que bate com o hash aleatório), mas a regra não pode depender disso
        when(userRepository.findByEmail("ninguem@exemplo.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("hash-falso");
        when(passwordEncoder.matches("qualquer", "hash-falso")).thenReturn(true);

        // When / Then
        assertThatThrownBy(() -> authService.login(new LoginRequest("ninguem@exemplo.com", "qualquer")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void deveRegistrarAFalhaDoEmailQuandoASenhaEstaErrada() {
        User usuario = UserFactory.comId(7L);
        when(userRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(usuario));

        assertThatThrownBy(() -> authService.login(new LoginRequest(" Ana@Exemplo.com ", "errada")))
                .isInstanceOf(BusinessException.class);

        // A contagem usa o e-mail normalizado: variações de digitação contam como o mesmo e-mail
        verify(rateLimiter).loginFailed("ana@exemplo.com");
        verify(rateLimiter, never()).loginSucceeded(anyString());
    }

    @Test
    void deveZerarAsFalhasDoEmailQuandoOLoginDaCerto() {
        User usuario = UserFactory.comId(7L);
        when(userRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("senha-segura-123", usuario.getPasswordHash())).thenReturn(true);

        authService.login(new LoginRequest("ana@exemplo.com", "senha-segura-123"));

        verify(rateLimiter).loginSucceeded("ana@exemplo.com");
        verify(rateLimiter, never()).loginFailed(anyString());
    }

    @Test
    void deveRecusarCom429SemConferirASenhaQuandoOEmailEstaBloqueado() {
        // Given: tentativas erradas demais para este e-mail
        doThrow(new TooManyRequestsException(Duration.ofMinutes(15))).when(rateLimiter).checkLoginAllowed("ana@exemplo.com");

        // When / Then: nem consulta o banco nem roda o BCrypt (mesmo que a senha estivesse certa)
        assertThatThrownBy(() -> authService.login(new LoginRequest("ana@exemplo.com", "senha-segura-123")))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        verifyNoInteractions(userRepository, passwordEncoder, jwtService);
    }

    // ---------- changePassword ----------

    private static ChangePasswordRequest troca(String atual, String nova) {
        return new ChangePasswordRequest(atual, nova);
    }

    @Test
    void deveTrocarASenhaMarcarAHoraDaTrocaEDevolverUmTokenNovo() {
        // Given
        User ana = UserFactory.comId(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(ana));
        when(passwordEncoder.matches("senha-atual-123", "$2a$10$hashDeTeste")).thenReturn(true);
        when(passwordEncoder.matches("senha-nova-456", "$2a$10$hashDeTeste")).thenReturn(false);
        when(passwordEncoder.encode("senha-nova-456")).thenReturn("hash-novo");
        when(jwtService.generateToken(ana)).thenReturn("token-novo");
        when(jwtService.expiresInSeconds()).thenReturn(3600L);

        // When
        AuthResponse resposta = authService.changePassword(7L, troca("senha-atual-123", "senha-nova-456"));

        // Then: hora da troca em segundos (precisão do iat do JWT), link pendente cancelado, bloqueio zerado
        assertThat(ana.getPasswordHash()).isEqualTo("hash-novo");
        assertThat(ana.getPasswordChangedAt()).isEqualTo(Instant.parse("2026-12-02T12:00:00Z"));
        assertThat(resposta.accessToken()).isEqualTo("token-novo");
        assertThat(resposta.tokenType()).isEqualTo("Bearer");
        verify(resetTokenRepository).deleteById(7L);
        verify(rateLimiter).checkLoginAllowed("ana@exemplo.com");
        verify(rateLimiter).loginSucceeded("ana@exemplo.com");
    }

    @Test
    void deveRecusarSenhaAtualIncorretaNoCampoEContarComoFalhaDeLogin() {
        User ana = UserFactory.comId(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(ana));
        when(passwordEncoder.matches("errada", "$2a$10$hashDeTeste")).thenReturn(false);

        assertThatThrownBy(() -> authService.changePassword(7L, troca("errada", "senha-nova-456")))
                .isInstanceOf(FieldValidationException.class)
                .hasMessage("Senha atual incorreta.")
                .extracting(e -> ((FieldValidationException) e).getField()).isEqualTo("currentPassword");
        verify(rateLimiter).loginFailed("ana@exemplo.com");
        assertThat(ana.getPasswordHash()).isEqualTo("$2a$10$hashDeTeste");
        assertThat(ana.getPasswordChangedAt()).isNull();
        verifyNoInteractions(resetTokenRepository, jwtService);
    }

    @Test
    void deveRecusarNovaSenhaIgualAAtual() {
        User ana = UserFactory.comId(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(ana));
        when(passwordEncoder.matches("senha-atual-123", "$2a$10$hashDeTeste")).thenReturn(true);

        assertThatThrownBy(() -> authService.changePassword(7L, troca("senha-atual-123", "senha-atual-123")))
                .isInstanceOf(FieldValidationException.class)
                .hasMessage("A nova senha deve ser diferente da atual.")
                .extracting(e -> ((FieldValidationException) e).getField()).isEqualTo("newPassword");
        verify(passwordEncoder, never()).encode(anyString());
        verify(rateLimiter, never()).loginFailed(anyString());
    }

    @Test
    void deveRecusarComBloqueioAntesDeConferirASenhaAtual() {
        when(userRepository.findById(7L)).thenReturn(Optional.of(UserFactory.comId(7L)));
        doThrow(new TooManyRequestsException(Duration.ofMinutes(15)))
                .when(rateLimiter).checkLoginAllowed("ana@exemplo.com");

        assertThatThrownBy(() -> authService.changePassword(7L, troca("senha-atual-123", "senha-nova-456")))
                .isInstanceOf(TooManyRequestsException.class);
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void deveResponder404QuandoAContaNaoExisteMais() {
        when(userRepository.findById(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.changePassword(7L, troca("senha-atual-123", "senha-nova-456")))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
