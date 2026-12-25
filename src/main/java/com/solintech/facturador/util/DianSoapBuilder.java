package com.solintech.facturador.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Base64;

@Component
public class DianSoapBuilder {

    private static final String SOAP_NS =
            "http://www.w3.org/2003/05/soap-envelope";

    private static final String WSA_NS =
            "http://www.w3.org/2005/08/addressing";

    private static final String WCF_NS =
            "http://wcf.dian.colombia";

    private static final String ACTION =
            "http://wcf.dian.colombia/"
            + "IWcfDianCustomerServices/SendTestSetAsync";

    @Value("${dian.url}")
    private String dianUrl;

    public String buildSendTestSetAsync(
            String zipName,
            byte[] zipBytes,
            String testSetId) {

        String contentBase64 = Base64.getEncoder()
                .encodeToString(zipBytes);

        return buildSendTestSetAsyncBase64(
                zipName,
                contentBase64,
                testSetId
        );
    }

    public String buildSendTestSetAsyncBase64(
            String zipName,
            String contentBase64,
            String testSetId) {

        if (zipName == null || zipName.isBlank()) {
            throw new IllegalArgumentException("zipName es obligatorio");
        }

        if (contentBase64 == null || contentBase64.isBlank()) {
            throw new IllegalArgumentException("contentBase64 es obligatorio");
        }

        if (testSetId == null || testSetId.isBlank()) {
            throw new IllegalArgumentException("testSetId es obligatorio");
        }

        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <s:Envelope
                    xmlns:s="%s"
                    xmlns:a="%s"
                    xmlns:wcf="%s">

                    <s:Header>

                        <a:Action s:mustUnderstand="1">%s</a:Action>

                        <a:To s:mustUnderstand="1">%s</a:To>

                    </s:Header>

                    <s:Body>

                        <wcf:SendTestSetAsync>

                            <wcf:fileName>%s</wcf:fileName>

                            <wcf:contentFile>%s</wcf:contentFile>

                            <wcf:testSetId>%s</wcf:testSetId>

                        </wcf:SendTestSetAsync>

                    </s:Body>

                </s:Envelope>
                """.formatted(
                SOAP_NS,
                WSA_NS,
                WCF_NS,
                xmlEscape(ACTION),
                xmlEscape(dianUrl),
                xmlEscape(zipName),
                xmlEscape(contentBase64),
                xmlEscape(testSetId)
        );
    }

    private String xmlEscape(String value) {

        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}