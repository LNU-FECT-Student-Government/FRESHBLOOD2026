package ua.lnu.campus.reservation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CampusReservationApplication {
    public static void main(String[] args) { SpringApplication.run(CampusReservationApplication.class, args); }
}
