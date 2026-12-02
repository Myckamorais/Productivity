-- Fase 9 (parte 1): quando a senha foi trocada pela última vez (alterar senha logado ou "esqueci minha senha").
-- O filtro JWT recusa tokens emitidos antes deste instante: trocar a senha derruba as sessões abertas com a antiga.
-- Nula para quem nunca trocou a senha (todos os tokens dessas contas seguem valendo até expirar).
ALTER TABLE users ADD COLUMN password_changed_at TIMESTAMP WITH TIME ZONE;
