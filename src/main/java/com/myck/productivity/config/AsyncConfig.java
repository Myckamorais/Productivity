package com.myck.productivity.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Liga o {@code @Async}: o e-mail de redefinição de senha é enviado em segundo plano, no executor padrão do
 * Spring Boot (applicationTaskExecutor), sem segurar a resposta da requisição.
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
