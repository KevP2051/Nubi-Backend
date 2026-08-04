package com.numi.infrastructure.mail;

import com.numi.common.event.UserRegisteredEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;


@Component
@RequiredArgsConstructor
@Slf4j
public class WelcomeEmailListener {

    private final EmailSender emailSender;

    
    @TransactionalEventListener
    public void onUserRegistered(UserRegisteredEvent event) {
        try {
            emailSender.sendWelcomeEmail(event.email(), event.fullName());
        } catch (EmailDeliveryException e) {
            // Un saludo perdido no es motivo para reventar un registro que ya está
            // confirmado en base de datos: el usuario tiene su cuenta y puede entrar.
            log.warn("No se pudo enviar la bienvenida al usuario {}: {}", event.userId(), e.getMessage());
        }
    }
}
