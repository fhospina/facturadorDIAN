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

import com.solintech.facturador.util.SoapXmlSigner2;

import javax.net.ssl.SSLContext;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import org.xml.sax.InputSource;

import java.io.StringReader;

@Service
public class DianSoapService {
    private static final String DIAN_URL = "https://vpfe-hab.dian.gov.co/WcfDianCustomerServices.svc";
    
    @Value("${dian.certificate.path}")
    private String certificadoPath;

    @Value("${dian.certificate.password}")
    private String certificadoPassword;

    @Value("${dian.emisor.nit}")
    private String nit;

    @Value("${dian.software.id}")
    private String softwareId;

    
    private CloseableHttpClient createHttpClient() throws Exception {
        // Utiliza el truststore y la validación de hostname estándar de Java.
        return HttpClients.createDefault();
    }
    
    public String enviarTestSet(byte[] zipContent, String fileName) {
        return enviarTestSetDetallado(zipContent, fileName).zipKey();
    }

    public com.solintech.facturador.dto.DianEnvioResultado enviarTestSetDetallado(
            byte[] zipContent, String fileName) {
        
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
            
            //System.out.println("📝 Firmando SOAP con certificado digital...");
            
            // 2. Firmar el SOAP
            String soapFirmado = SoapXmlSigner2.firmarSoapDIAN(
                soapSinFirmar,
                certificadoPath,
                certificadoPassword,
                nit,
                softwareId
            );
            
            //System.out.println("✅ SOAP firmado correctamente");
            //System.out.println();
            
            // 3. Enviar a la DIAN
            try (CloseableHttpClient httpClient = createHttpClient()) {
                
            	String action =
            		    "http://wcf.dian.colombia/IWcfDianCustomerServices/SendTestSetAsync";

        		HttpPost httpPost = new HttpPost(DIAN_URL);

        		httpPost.setHeader("Accept", "application/soap+xml");
        		httpPost.setHeader("SOAPAction", action);

        		ContentType soapContentType = ContentType.parse(
        		    "application/soap+xml; charset=UTF-8; action=\"" + action + "\""
        		);

        		StringEntity entity = new StringEntity(
        		    soapFirmado,
        		    soapContentType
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
                        
                        String trackId = extractZipKey(responseBody);
                        System.out.println("🎫 TrackId recibido: " + trackId);
                        System.out.println("╚═══════════════════════════════════════════════╝");
                        
                        return new com.solintech.facturador.dto.DianEnvioResultado(
                            trackId, responseBody);
                        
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
    
    private static final String SEND_BILL_SYNC_ACTION =
            "http://wcf.dian.colombia/IWcfDianCustomerServices/SendBillSync";

    /** Envía un ZIP de un único documento UBL mediante SendBillSync. */
    public com.solintech.facturador.dto.DianFacturaSyncResultado enviarFacturaSync(
            byte[] zipContent, String fileName) {

        if (zipContent == null || zipContent.length == 0) {
            throw new IllegalArgumentException("El ZIP de la factura está vacío.");
        }
        if (fileName == null || !fileName.toLowerCase().endsWith(".zip")) {
            throw new IllegalArgumentException("El nombre del archivo debe terminar en .zip.");
        }

        String base64Zip = Base64.getEncoder().encodeToString(zipContent);
        String soapSinFirmar = buildSoapSendBillSync(fileName, base64Zip);

        try {
            String soapFirmado = SoapXmlSigner2.firmarSoapDIAN(
                    soapSinFirmar, certificadoPath, certificadoPassword, nit, softwareId,
                    SEND_BILL_SYNC_ACTION, DIAN_URL);

            try (CloseableHttpClient httpClient = createHttpClient()) {
                HttpPost httpPost = new HttpPost(DIAN_URL);
                httpPost.setHeader("Accept", "application/soap+xml");
                httpPost.setHeader("SOAPAction", SEND_BILL_SYNC_ACTION);
                httpPost.setEntity(new StringEntity(
                        soapFirmado,
                        ContentType.parse("application/soap+xml; charset=UTF-8; action=\""
                                + SEND_BILL_SYNC_ACTION + "\"")));

                try (CloseableHttpResponse response = httpClient.execute(httpPost)) {
                    int status = response.getCode();
                    String body = EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
                    if (status < 200 || status >= 300) {
                        throw new RuntimeException("DIAN HTTP " + status + ": " + body);
                    }
                    return parseSendBillSyncResponse(body);
                }
            }
        } catch (Exception e) {
            // No reintentar automáticamente: ante timeout DIAN pudo haber recibido el documento.
            throw new RuntimeException("No fue posible confirmar la respuesta de SendBillSync. "
                    + "Verifica el estado en DIAN antes de reenviar. Causa: " + e.getMessage(), e);
        }
    }

    private String buildSoapSendBillSync(String fileName, String base64Content) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<soap12:Envelope xmlns:soap12=\"http://www.w3.org/2003/05/soap-envelope\" "
                + "xmlns:wcf=\"http://wcf.dian.colombia\">"
                + "<soap12:Header/><soap12:Body><wcf:SendBillSync>"
                + "<wcf:fileName>" + escapeXml(fileName) + "</wcf:fileName>"
                + "<wcf:contentFile>" + base64Content + "</wcf:contentFile>"
                + "</wcf:SendBillSync></soap12:Body></soap12:Envelope>";
    }

    private String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }

    private com.solintech.facturador.dto.DianFacturaSyncResultado parseSendBillSyncResponse(String soap) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            Document d = f.newDocumentBuilder().parse(new InputSource(new StringReader(soap)));
            String validText = firstElementText(d, "IsValid");
            Boolean valid = validText == null || validText.isBlank() ? null : Boolean.valueOf(validText);
            return new com.solintech.facturador.dto.DianFacturaSyncResultado(
                    valid, firstElementText(d, "StatusCode"), firstElementText(d, "StatusDescription"),
                    firstElementText(d, "StatusMessage"), firstElementText(d, "ErrorMessage"),
                    firstElementText(d, "XmlDocumentKey"), firstElementText(d, "XmlBase64Bytes"), soap);
        } catch (Exception e) {
            throw new RuntimeException("No se pudo interpretar la respuesta SendBillSync de DIAN.", e);
        }
    }

    private String firstElementText(Document d, String localName) {
        NodeList nodes = d.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) return null;
        String value = nodes.item(0).getTextContent();
        return value == null ? null : value.trim();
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

    private String extractZipKey(String soapResponse) {

        try {
            DocumentBuilderFactory factory =
                    DocumentBuilderFactory.newInstance();

            factory.setNamespaceAware(true);

            // Protección contra XML externo (XXE).
            factory.setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl",
                    true
            );

            factory.setFeature(
                    "http://xml.org/sax/features/external-general-entities",
                    false
            );

            factory.setFeature(
                    "http://xml.org/sax/features/external-parameter-entities",
                    false
            );

            DocumentBuilder builder = factory.newDocumentBuilder();

            Document document = builder.parse(
                    new InputSource(new StringReader(soapResponse))
            );

            NodeList nodes = document.getElementsByTagNameNS(
                    "*",
                    "ZipKey"
            );

            if (nodes.getLength() == 0) {
                throw new RuntimeException(
                        "No se encontró ZipKey en la respuesta DIAN."
                );
            }

            String zipKey = nodes.item(0)
                    .getTextContent()
                    .trim();

            if (!zipKey.matches(
                    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")) {

                throw new RuntimeException(
                        "El ZipKey recibido no tiene formato UUID válido: "
                        + zipKey
                );
            }

            return zipKey;

        } catch (Exception e) {

            throw new RuntimeException(
                    "Error extrayendo ZipKey de la respuesta DIAN.",
                    e
            );
        }
    }
}