package com.numi.infrastructure.mail;

import java.time.Duration;


public interface EmailSender {

    /**
     * @param resetToken token en claro. Es el único momento en que existe fuera
     *                   del cliente: en BD solo está su hash.
     */
    void sendPasswordResetEmail(String toEmail, String fullName, String resetToken, Duration validFor);


    void sendWelcomeEmail(String toEmail, String fullName);
}
