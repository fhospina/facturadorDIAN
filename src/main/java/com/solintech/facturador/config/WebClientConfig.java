package com.solintech.facturador.config;

import java.time.Duration;

import org.apache.xml.security.Init;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;

import jakarta.annotation.PostConstruct;
import reactor.netty.http.client.HttpClient;

@Configuration
public class WebClientConfig {

	@Bean
	public WebClient.Builder webClientBuilder() {

	    HttpClient httpClient = HttpClient.create()
	            .responseTimeout(Duration.ofSeconds(60));

	    return WebClient.builder()
	    		.filter((request, next) -> {
	    	        System.out.println("HEADERS >>> " + request.headers());
	    	        return next.exchange(request);
	    	    })
	    		.clientConnector(new ReactorClientHttpConnector(httpClient));
	}
	
	@PostConstruct
    public void init() {
        Init.init();
    }

}
