package ua.lnu.campus.reservation.notifications;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailNotificationService {
    private final ObjectProvider<JavaMailSender> sender;
    private final String from;
    private final String host;
    public EmailNotificationService(ObjectProvider<JavaMailSender> sender,@Value("${app.notifications.from}") String from,@Value("${spring.mail.host:}") String host){this.sender=sender;this.from=from;this.host=host;}
    public boolean isAvailable(){return !host.isBlank()&&sender.getIfAvailable()!=null;}
    public void send(String to,String subject,String body){
        JavaMailSender mail=sender.getIfAvailable();
        if(mail==null||host.isBlank()) throw new IllegalStateException("SMTP is not configured");
        var message=new SimpleMailMessage(); message.setFrom(from); message.setTo(to); message.setSubject(subject); message.setText(body); mail.send(message);
    }
}
