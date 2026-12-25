package com.solintech.facturador;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class FacturadorDianApplication {
    static {
        System.setProperty("org.apache.xml.security.ignoreLineBreaks", "true");
    }
	public static void main(String[] args) {
		SpringApplication.run(FacturadorDianApplication.class, args);
	}

}
