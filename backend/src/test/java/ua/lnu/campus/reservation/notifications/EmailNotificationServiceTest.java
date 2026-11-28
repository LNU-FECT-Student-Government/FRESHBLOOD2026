package ua.lnu.campus.reservation.notifications;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class EmailNotificationServiceTest {
    @SuppressWarnings("unchecked")
    @Test void sendsMailUsingConfiguredSenderAndFromAddress() {
        ObjectProvider<JavaMailSender> provider=mock(ObjectProvider.class);
        JavaMailSender sender=mock(JavaMailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        var service=new EmailNotificationService(provider,"rooms@example.test","smtp.example.test");

        service.send("student@example.test","Reservation reminder","Your booking starts soon.");

        var mail=org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(mail.capture());
        assertEquals("rooms@example.test",mail.getValue().getFrom());
        assertArrayEquals(new String[]{"student@example.test"},mail.getValue().getTo());
        assertEquals("Reservation reminder",mail.getValue().getSubject());
        assertEquals("Your booking starts soon.",mail.getValue().getText());
    }

    @SuppressWarnings("unchecked")
    @Test void refusesToSendWhenSmtpHostIsMissing() {
        ObjectProvider<JavaMailSender> provider=mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mock(JavaMailSender.class));
        var service=new EmailNotificationService(provider,"rooms@example.test","");

        assertFalse(service.isAvailable());
        assertThrows(IllegalStateException.class,()->service.send("student@example.test","Subject","Body"));
    }

    @SuppressWarnings("unchecked")
    @Test void reportsUnavailableWhenNoMailSenderBeanExists() {
        ObjectProvider<JavaMailSender> provider=mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        var service=new EmailNotificationService(provider,"rooms@example.test","smtp.example.test");
        assertFalse(service.isAvailable());
    }
}
