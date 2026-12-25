package com.solintech.facturador.util;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;


import java.time.Duration;

@Service
public class DianSoapClient {

    private static final String ACTION =
            "http://wcf.dian.colombia/"
            + "IWcfDianCustomerServices/SendTestSetAsync";

    private final WebClient webClient;
    private final DianSoapBuilder soapBuilder;
    private final DianWsSecuritySigner securitySigner;

    @Value("${dian.url}")
    private String dianUrl;

    @Value("${dian.http.timeout-seconds:60}")
    private long timeoutSeconds;

    public DianSoapClient(
            WebClient dianWebClient,
            DianSoapBuilder soapBuilder,
            DianWsSecuritySigner securitySigner) {

        this.webClient = dianWebClient;
        this.soapBuilder = soapBuilder;
        this.securitySigner = securitySigner;
    }

    public DianSoapResponse sendTestSetAsync(
            String zipName,
            byte[] zipBytes,
            String testSetId) throws Exception {

        String soap = soapBuilder.buildSendTestSetAsync(
                zipName,
                zipBytes,
                testSetId
        );

        String signedSoap = securitySigner.sign(soap);

        return send(signedSoap);
    }

    private DianSoapResponse send(String signedSoap) {

        String contentType =
                "application/soap+xml; charset=utf-8; action=\""
                + ACTION + "\"";

        return webClient
                .post()
                .uri(dianUrl)
                .header(
                        HttpHeaders.CONTENT_TYPE,
                        contentType
                )
                .header(
                        HttpHeaders.ACCEPT,
                        "application/soap+xml"
                )
                .bodyValue(signedSoap)
                .exchangeToMono(response ->
                        response.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .map(body ->
                                        new DianSoapResponse(
                                                response.statusCode().value(),
                                                body
                                        )
                                )
                )
                .block(Duration.ofSeconds(timeoutSeconds));
    }
}