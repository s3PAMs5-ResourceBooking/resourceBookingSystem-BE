package pl.rbs.reservations.notification.application;

/**
 * Wysyłka wiadomości e-mail (w środowisku deweloperskim przechwytywanych przez Mailpit).
 */
public interface EmailSender {

    /**
     * @return {@code true}, jeśli wiadomość została przekazana do serwera SMTP
     */
    boolean send(String to, String subject, String title, String body, String link);
}
