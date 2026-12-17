package com.pulsewatch;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CheckServiceEmailTests {

    @Test
    void sslWarningBuildsAndSendsCorrectEmail() throws Exception {
        MonitorRepo monitors = mock(MonitorRepo.class);
        ResultRepo results = mock(ResultRepo.class);
        IncidentRepo incidents = mock(IncidentRepo.class);
        UserRepo users = mock(UserRepo.class);
        DailyRepo daily = mock(DailyRepo.class);
        Live live = mock(Live.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> mail = mock(ObjectProvider.class);

        when(mail.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenAnswer(invocation ->
                new MimeMessage(Session.getInstance(new Properties())));

        User user = new User();
        user.email = "test@example.com";
        when(users.findById(42L)).thenReturn(Optional.of(user));

        CheckService service = new CheckService(
                monitors, results, incidents, users, daily, live, mail,
                "alerts@example.com", "https://dashboard.example.com");
        try {
            Monitor monitor = new Monitor();
            monitor.id = 7L;
            monitor.userId = 42L;
            monitor.name = "SSL Test";
            monitor.url = "https://example.com";
            monitor.sslExpiresAt = Instant.parse("2027-01-01T00:00:00Z");

            // Invoke the existing private SSL notification path without changing
            // production code or sending any real email.
            Class<?> alertType = Class.forName("com.pulsewatch.CheckService$AlertType");
            @SuppressWarnings({"rawtypes", "unchecked"})
            Object ssl = Enum.valueOf((Class) alertType, "SSL");
            Method sendAlert = CheckService.class.getDeclaredMethod(
                    "sendAlert", Monitor.class, alertType,
                    Instant.class, Instant.class, Long.class);
            sendAlert.setAccessible(true);
            sendAlert.invoke(service, monitor, ssl, Instant.now(), null, 10L);

            var captured = org.mockito.ArgumentCaptor.forClass(MimeMessage.class);
            verify(sender, times(1)).send(captured.capture());
            MimeMessage message = captured.getValue();

            assertEquals("[PulseWatch] SSL certificate warning — SSL Test",
                    message.getSubject());
            assertEquals("test@example.com",
                    message.getAllRecipients()[0].toString());

            String body = extractText(message.getContent());
            assertTrue(body.contains("SSL CERTIFICATE WARNING"));
            assertTrue(body.contains("10"));
            assertTrue(body.contains("https://example.com"));
            assertTrue(body.contains("SSL Test"));
        } finally {
            service.stop();
        }
    }

    private static String extractText(Object content) throws Exception {
        if (content instanceof String text) {
            return text;
        }
        if (content instanceof Multipart multipart) {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart part = multipart.getBodyPart(i);
                all.append(extractText(part.getContent()));
            }
            return all.toString();
        }
        return "";
    }
}
