-- Fase 9 (parte 2): "Esqueci minha senha".
-- password_reset_tokens: código de uso único enviado por e-mail para redefinir a senha.
--   Um código ativo por usuário (user_id é a chave): pedir outro link substitui o anterior.
--   Só o hash SHA-256 do código fica no banco; quem ler a tabela não consegue montar um link válido.
--   A linha é apagada assim que o código é usado, e um código vencido é recusado.
CREATE TABLE password_reset_tokens (
    user_id    BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    token_hash VARCHAR(64)              NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_password_reset_tokens_hash UNIQUE (token_hash)
);
