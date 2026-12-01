package pl.rbs.reservations.notification.infrastructure;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import pl.rbs.reservations.config.AppProperties;
import pl.rbs.reservations.testsupport.Fixtures;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmtpEmailSenderTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);

    @Test
    void rendersTemplateWithAbsoluteLink() {
        String html = sender(Fixtures.properties()).render("Rezerwacja zatwierdzona", "Treść wiadomości",
                "/reservations/1");

        assertThat(html)
                .contains("Rezerwacja zatwierdzona")
                .contains("Treść wiadomości")
                .contains("href=\"http://localhost:5173/reservations/1\"");
    }

    @Test
    void sendsHtmlMessage() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));

        boolean sent = sender(Fixtures.properties()).send("jan@test.local", "Temat", "Tytuł", "Treść", null);

        assertThat(sent).isTrue();
        verify(mailSender).send(any(MimeMessage.class));
    }

    @Test
    void smtpFailureIsReportedNotThrown() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("smtp down")).when(mailSender).send(any(MimeMessage.class));

        assertThat(sender(Fixtures.properties()).send("jan@test.local", "Temat", "Tytuł", "Treść", null)).isFalse();
    }

    @Test
    void disabledMailIsSkipped() {
        AppProperties base = Fixtures.properties();
        AppProperties disabled = new AppProperties(base.timeZone(), base.frontendUrl(), base.publicApiUrl(),
                base.keycloak(), base.reservation(), base.waitlist(), new AppProperties.Mail(false, "x@y"),
                base.storage());

        assertThat(sender(disabled).send("jan@test.local", "Temat", "Tytuł", "Treść", null)).isFalse();
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @SuppressWarnings("unchecked")
    private SmtpEmailSender sender(AppProperties properties) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mailSender);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return new SmtpEmailSender(provider, engine, properties);
    }
}
