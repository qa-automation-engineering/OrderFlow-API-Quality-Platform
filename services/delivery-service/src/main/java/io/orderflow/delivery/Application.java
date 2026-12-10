package io.orderflow.delivery;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
@SpringBootApplication(scanBasePackages={"io.orderflow.delivery", "io.orderflow.runtime"})
@EnableScheduling
public class Application { public static void main(String[] args) { SpringApplication.run(Application.class, args); } }
