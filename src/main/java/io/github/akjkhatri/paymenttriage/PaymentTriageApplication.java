package io.github.akjkhatri.paymenttriage;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PaymentTriageApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentTriageApplication.class, args);
    }
}
