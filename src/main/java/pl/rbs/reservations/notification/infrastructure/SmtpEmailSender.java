package pl.rbs.reservations.notification.infrastructure;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.notification.application.EmailSender;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Wiadomości HTML z szablonu Thymeleaf {@code templates/mail/notification.html}.
 * Błąd SMTP nie przerywa procesu biznesowego — powiadomienie in-app i tak powstaje.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SmtpEmailSender implements EmailSender {

    static final String TEMPLATE = "mail/notification";

    private final ObjectProvider<JavaMailSender> mailSender;
    private final ITemplateEngine templateEngine;
    private final AppProperties properties;

    @Override
    public boolean send(String to, String subject, String title, String body, String link) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (!properties.mail().enabled() || sender == null) {
            log.debug("Wysyłka e-mail wyłączona — pomijam wiadomość do {}", to);
            return false;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.mail().from());
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(render(title, body, link), true);
            sender.send(message);
            return true;
        } catch (MessagingException | MailException ex) {
            log.warn("Nie udało się wysłać e-maila do {}: {}", to, ex.getMessage());
            return false;
        }
    }

    String render(String title, String body, String link) {
        Context context = new Context(Locale.forLanguageTag("pl"));
        context.setVariable("title", title);
        context.setVariable("body", body);
        context.setVariable("link", link == null ? null : properties.frontendUrl() + link);
        context.setVariable("appUrl", properties.frontendUrl());
        return templateEngine.process(TEMPLATE, context);
    }
}
