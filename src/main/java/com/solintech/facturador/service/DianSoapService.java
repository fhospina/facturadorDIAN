package com.solintech.facturador.service;

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.io.HttpClientConnectionManager;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.TrustAllStrategy;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.ssl.SSLContextBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.solintech.facturador.util.SoapXmlSigner;
import com.solintech.facturador.util.SoapXmlSigner2;

import javax.net.ssl.SSLContext;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class DianSoapService {
    private static final String DIAN_URL = "https://vpfe-hab.dian.gov.co/WcfDianCustomerServices.svc";
    
    //@Value("${dian.certificado.path}")
    private String certificadoPath = "G:\\proyectos_spring\\facturadorDIAN\\src\\main\\resources\\certs\\SOLUCION_E_INNOVACION_TECNOLOGICA_SAS.p12";
    
    //@Value("${dian.certificado.password}")
    private String certificadoPassword = "ercjKcNmIWfBalVo";
    private String nit = "900344301";
    private String softwareId = "36dfed8b-931d-45d7-bd8d-580663bb69e8";

    
    private CloseableHttpClient createHttpClient() throws Exception {
        SSLContext sslContext = SSLContextBuilder.create()
            .loadTrustMaterial(new TrustAllStrategy())
            .build();
        
        SSLConnectionSocketFactory sslSocketFactory = new SSLConnectionSocketFactory(
            sslContext,
            NoopHostnameVerifier.INSTANCE
        );
        
        HttpClientConnectionManager connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
            .setSSLSocketFactory(sslSocketFactory)
            .build();

        
        return HttpClients.custom()
            .setConnectionManager(connectionManager)
            .build();
    }
    
    public String enviarTestSet(byte[] zipContent, String fileName) {
        
        String testSetId = "43c06105-8b99-4626-a0f4-3d5fa39c02f7";//UUID.randomUUID().toString();
        String base64Zip = Base64.getEncoder().encodeToString(zipContent);
        
        /*System.out.println("╔═══════════════════════════════════════════════╗");
        System.out.println("║  ENVIANDO TESTSET A LA DIAN (FIRMADO)         ║");
        System.out.println("╚═══════════════════════════════════════════════╝");
        System.out.println("📁 Archivo: " + fileName);
        System.out.println("🆔 TestSetId: " + testSetId);
        System.out.println("📦 Tamaño: " + zipContent.length + " bytes");
        System.out.println("🔐 Certificado: " + certificadoPath);
        System.out.println();*/
        
        try {
            // 1. Construir SOAP sin firmar
            String soapSinFirmar = buildSoap12Request(fileName, base64Zip, testSetId);
            
            System.out.println("📝 Firmando SOAP con certificado digital...");
            
            // 2. Firmar el SOAP
            String soapFirmado = SoapXmlSigner2.firmarSoapDIAN(
                soapSinFirmar,
                certificadoPath,
                certificadoPassword,
                nit,
                softwareId
            );
            
            System.out.println("✅ SOAP firmado correctamente");
            System.out.println();
            
            // 3. Enviar a la DIAN
            try (CloseableHttpClient httpClient = createHttpClient()) {
                
                HttpPost httpPost = new HttpPost(DIAN_URL);
                httpPost.setHeader("Content-Type", "application/soap+xml; charset=utf-8");
                httpPost.setHeader("Accept", "application/soap+xml");
                
                StringEntity entity = new StringEntity(
                    soapFirmado,
                    ContentType.create("application/soap+xml", StandardCharsets.UTF_8)
                );
                httpPost.setEntity(entity);
                
                System.out.println("🚀 Enviando a la DIAN...");
                
                try (CloseableHttpResponse response = httpClient.execute(httpPost)) {
                    
                    int statusCode = response.getCode();
                    String responseBody = EntityUtils.toString(
                        response.getEntity(),
                        StandardCharsets.UTF_8
                    );
                    
                    System.out.println("📬 Respuesta:");
                    System.out.println("   Status: " + statusCode);
                    System.out.println();
                    
                    if (statusCode == 200) {
                        System.out.println("   ✅ ¡ÉXITO!");
                        System.out.println();
                        System.out.println("Respuesta completa:");
                        System.out.println(responseBody);
                        System.out.println();
                        
                        String trackId = extractTrackId(responseBody);
                        System.out.println("🎫 TrackId recibido: " + trackId);
                        System.out.println("╚═══════════════════════════════════════════════╝");
                        
                        return trackId;
                        
                    } else {
                        System.err.println("   ❌ ERROR " + statusCode);
                        System.err.println();
                        System.err.println("Respuesta de error:");
                        System.err.println(responseBody);
                        System.err.println("╚═══════════════════════════════════════════════╝");
                        
                        throw new RuntimeException("Error DIAN [" + statusCode + "]: " + responseBody);
                    }
                }
            }
            
        } catch (Exception e) {
            System.err.println("💥 Error: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Error enviando a DIAN: " + e.getMessage(), e);
        }
    }
    
    private String buildSoap12Request(String fileName, String base64Content, String testSetId) {
        return String.format(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<soap12:Envelope xmlns:soap12=\"http://www.w3.org/2003/05/soap-envelope\" " +
            "xmlns:wcf=\"http://wcf.dian.colombia\">" +
            "<soap12:Header/>" +
            "<soap12:Body>" +
            "<wcf:SendTestSetAsync>" +
            "<wcf:fileName>%s</wcf:fileName>" +
            "<wcf:contentFile>%s</wcf:contentFile>" +
            "<wcf:testSetId>%s</wcf:testSetId>" +
            "</wcf:SendTestSetAsync>" +
            "</soap12:Body>" +
            "</soap12:Envelope>",
            fileName, base64Content, testSetId
        );
    }
    
    private String extractTrackId(String soapResponse) {
        Pattern pattern = Pattern.compile(
            "<([a-zA-Z0-9:]+)?SendTestSetAsyncResult>(.*?)</([a-zA-Z0-9:]+)?SendTestSetAsyncResult>",
            Pattern.DOTALL
        );
        Matcher matcher = pattern.matcher(soapResponse);
        
        if (matcher.find()) {
            return matcher.group(2).trim();
        }
        
        throw new RuntimeException("No se pudo extraer trackId de la respuesta");
    }
}