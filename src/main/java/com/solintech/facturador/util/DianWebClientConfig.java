package com.solintech.facturador.util;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class DianWebClientConfig {

    @Bean
    public WebClient dianWebClient(WebClient.Builder builder) {
        return builder.build();
    }
}