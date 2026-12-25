
package com.solintech.facturador.service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamWriter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import com.solintech.facturador.util.DianWsSecuritySigner;

@Service
public class DianService {

    private static final String SOAP_NS =
            "http://www.w3.org/2003/05/soap-envelope";

    private static final String WSA_NS =
            "http://www.w3.org/2005/08/addressing";

    private static final String WCF_NS =
            "http://wcf.dian.colombia";

    private static final String XSI_NS =
            "http://www.w3.org/2001/XMLSchema-instance";

    private static final String SOAP_ACTION =
            "http://wcf.dian.colombia/"
            + "IWcfDianCustomerServices/SendTestSetAsync";

    private static final String STATUS_ZIP_SOAP_ACTION =
            "http://wcf.dian.colombia/"
            + "IWcfDianCustomerServices/GetStatusZip";

    private final WebClient webClient;

    private final DianWsSecuritySigner wsSecuritySigner;

    private final URI dianUrl;

    public DianService(
            WebClient.Builder webClientBuilder,
            DianWsSecuritySigner wsSecuritySigner,
            @Value("${dian.url}") String dianUrl) {

        this.webClient = webClientBuilder.build();
        this.wsSecuritySigner = wsSecuritySigner;
        this.dianUrl = URI.create(dianUrl);
    }

    // =========================================================
    // 1. SEND TEST SET ASYNC
    // =========================================================

    /**
     * Envía un ZIP al ambiente de habilitación DIAN.
     */
    public Mono<DianSendTestSetResponse> sendTestSetAsync(
            Path zipPath,
            String testSetId) {

        return Mono.fromCallable(
                () -> prepareSignedSoap(zipPath, testSetId)
        )
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(this::sendSoap);
    }

    /**
     * Prepara y firma el SOAP de SendTestSetAsync.
     */
    private String prepareSignedSoap(
            Path zipPath,
            String testSetId) throws Exception {

        if (zipPath == null || !Files.exists(zipPath)) {
            throw new IllegalArgumentException(
                    "No existe el archivo ZIP: " + zipPath);
        }

        if (!Files.isRegularFile(zipPath)) {
            throw new IllegalArgumentException(
                    "La ruta no corresponde a un archivo");
        }

        if (testSetId == null || testSetId.isBlank()) {
            throw new IllegalArgumentException(
                    "El TestSetId es obligatorio");
        }

        String fileName = zipPath.getFileName().toString();

        if (!fileName.toLowerCase().endsWith(".zip")) {
            throw new IllegalArgumentException(
                    "El archivo debe tener extensión ZIP");
        }

        validateZip(zipPath);

        byte[] zipBytes = Files.readAllBytes(zipPath);

        if (zipBytes.length == 0) {
            throw new IllegalArgumentException(
                    "El archivo ZIP está vacío");
        }

        String contentFile =
                Base64.getEncoder().encodeToString(zipBytes);

        String soapXml = buildSoapRequest(
                fileName,
                contentFile,
                testSetId);

        /*System.out.println("========== SOAP ORIGINAL ==========");

        System.out.println(
            soapXml.replaceAll(
                "(?s)(<wcf:contentFile>).*?(</wcf:contentFile>)",
                "$1[BASE64 OCULTO]$2"
            )
        );
        System.out.println("===================================");
        */
        String signedSoap = wsSecuritySigner.sign(soapXml);

        /*System.out.println(
                "SOAP SendTestSetAsync firmado correctamente.");

        System.out.println("Archivo ZIP: " + fileName);

        System.out.println(
                "Tamaño ZIP: " + zipBytes.length + " bytes");

        System.out.println(
                "TestSetId configurado correctamente.");*/

        return signedSoap;
    }

    /**
     * Comprueba que el ZIP tenga contenido y que sus entradas
     * puedan leerse.
     */
    private void validateZip(Path zipPath) throws Exception {

        boolean hasFile = false;

        try (ZipFile zipFile = new ZipFile(zipPath.toFile())) {

            if (zipFile.size() == 0) {
                throw new IllegalArgumentException(
                        "El ZIP no contiene entradas");
            }

            Enumeration<? extends ZipEntry> entries =
                    zipFile.entries();

            while (entries.hasMoreElements()) {

                ZipEntry entry = entries.nextElement();

                if (entry.isDirectory()) {
                    continue;
                }

                hasFile = true;

                try (InputStream input =
                        zipFile.getInputStream(entry)) {

                    byte[] buffer = new byte[8192];

                    while (input.read(buffer) != -1) {
                        // Leer completamente la entrada.
                    }
                }
            }
        }

        if (!hasFile) {
            throw new IllegalArgumentException(
                    "El ZIP no contiene archivos");
        }
    }

    /**
     * Construye el SOAP 1.2 para SendTestSetAsync.
     */
    private String buildSoapRequest(
            String fileName,
            String contentFile,
            String testSetId) throws Exception {

        StringWriter stringWriter = new StringWriter();

        XMLOutputFactory factory =
                XMLOutputFactory.newFactory();

        XMLStreamWriter writer =
                factory.createXMLStreamWriter(stringWriter);

        writer.writeStartDocument("UTF-8", "1.0");

        writer.writeStartElement("s", "Envelope", SOAP_NS);

        writer.writeNamespace("s", SOAP_NS);
        writer.writeNamespace("a", WSA_NS);
        writer.writeNamespace("wcf", WCF_NS);

        // Header
        writer.writeStartElement("s", "Header", SOAP_NS);

        // Action
        writer.writeStartElement("a", "Action", WSA_NS);

        writer.writeAttribute(
                "s", SOAP_NS, "mustUnderstand", "1");

        writer.writeCharacters(SOAP_ACTION);

        writer.writeEndElement();

        // To
        writer.writeStartElement("a", "To", WSA_NS);

        writer.writeAttribute(
                "s", SOAP_NS, "mustUnderstand", "1");

        writer.writeCharacters(dianUrl.toString());

        writer.writeEndElement();

        writer.writeEndElement();

        // Body
        writer.writeStartElement("s", "Body", SOAP_NS);

        writer.writeStartElement(
                "wcf", "SendTestSetAsync", WCF_NS);

        writer.writeStartElement(
                "wcf", "fileName", WCF_NS);

        writer.writeCharacters(fileName);

        writer.writeEndElement();

        writer.writeStartElement(
                "wcf", "contentFile", WCF_NS);

        writer.writeCharacters(contentFile);

        writer.writeEndElement();

        writer.writeStartElement(
                "wcf", "testSetId", WCF_NS);

        writer.writeCharacters(testSetId);

        writer.writeEndElement();

        writer.writeEndElement();

        writer.writeEndElement();

        writer.writeEndElement();

        writer.writeEndDocument();

        writer.flush();
        writer.close();

        return stringWriter.toString();
    }

    /**
     * Envía el SOAP firmado a DIAN.
     */
    private Mono<DianSendTestSetResponse> sendSoap(
            String signedSoap) {

        MediaType soapContentType =
                MediaType.parseMediaType(
                        "application/soap+xml; charset=UTF-8; action=\""
                        + SOAP_ACTION + "\"");

        return webClient.post()
                .uri(dianUrl)
                .header(
                        HttpHeaders.CONTENT_TYPE,
                        soapContentType.toString())
                .header(
                        HttpHeaders.ACCEPT,
                        "application/soap+xml")
                .bodyValue(signedSoap)
                .exchangeToMono(response ->
                    response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(responseXml -> {

                            if (!response.statusCode()
                                    .is2xxSuccessful()) {

                                return Mono.error(
                                    new IllegalStateException(
                                        "Error HTTP DIAN: "
                                        + response.statusCode()
                                        + ". Respuesta: "
                                        + responseXml
                                    )
                                );
                            }

                            if (responseXml.isBlank()) {
                                return Mono.error(
                                    new IllegalStateException(
                                        "DIAN respondió sin contenido SOAP"
                                    )
                                );
                            }

                            try {

                            	/*System.out.println(
                            		    "========== RESPUESTA SOAP DIAN =========="
                            		);
                            		System.out.println(responseXml);
                            		System.out.println(
                            		    "========== FIN RESPUESTA SOAP =========="
                            		); */
                            		
                                DianSendTestSetResponse result =
                                        parseResponse(responseXml);

                                System.out.println(
                                        "Respuesta recibida desde DIAN.");

                                if (result.queued()) {

                                    System.out.println(
                                            "ZIP recibido. ZipKey: "
                                            + result.zipKey());

                                } else {

                                    System.out.println(
                                            "DIAN no entregó ZipKey.");

                                    System.out.println(
                                            "Errores iniciales: "
                                            + result.errors().size());
                                }

                                return Mono.just(result);

                            } catch (Exception e) {

                                return Mono.error(
                                        new IllegalStateException(
                                                "No se pudo interpretar "
                                                + "la respuesta SOAP de DIAN",
                                                e));
                            }
                        })
                );
    }

    /**
     * Interpreta SendTestSetAsyncResponse.
     */
    private DianSendTestSetResponse parseResponse(
            String responseXml) throws Exception {

        Document document = parseXml(responseXml);

        Element root = document.getDocumentElement();

        Element fault = findFirstElement(root, "Fault");

        if (fault != null) {

            String message = findText(fault, "Text");

            if (message == null || message.isBlank()) {
                message = findText(fault, "faultstring");
            }

            throw new IllegalStateException(
                    "SOAP Fault DIAN: "
                    + (message == null
                        ? "Error SOAP no especificado"
                        : message));
        }

        Element result = findFirstElement(
                root,
                "SendTestSetAsyncResult");

        if (result == null) {
            throw new IllegalStateException(
                    "No se encontró SendTestSetAsyncResult");
        }

        String zipKey = findText(result, "ZipKey");

        if (zipKey != null && zipKey.isBlank()) {
            zipKey = null;
        }

        List<DianInitialError> errors = new ArrayList<>();

        Element errorList =
                findFirstElement(result, "ErrorMessageList");

        if (errorList != null && !isNil(errorList)) {

            List<Element> errorElements =
                    findElements(
                            errorList,
                            "XmlParamsResponseTrackId");

            for (Element error : errorElements) {

                errors.add(
                    new DianInitialError(
                        findText(error, "DocumentKey"),
                        findText(error, "ProcessedMessage"),
                        findText(error, "XmlFileName"),
                        findText(error, "SenderCode"),
                        findText(error, "Success")
                    )
                );
            }

            if (errorElements.isEmpty()) {

                String message =
                        findText(errorList, "ProcessedMessage");

                if (message != null && !message.isBlank()) {

                    errors.add(
                        new DianInitialError(
                            findText(errorList, "DocumentKey"),
                            message,
                            findText(errorList, "XmlFileName"),
                            findText(errorList, "SenderCode"),
                            findText(errorList, "Success")
                        )
                    );
                }
            }
        }

        return new DianSendTestSetResponse(
                zipKey,
                List.copyOf(errors),
                responseXml);
    }

    // =========================================================
    // 2. GET STATUS ZIP
    // =========================================================

    /**
     * Consulta el estado de procesamiento de un ZIP enviado
     * previamente a DIAN.
     *
     * El trackId corresponde al ZipKey retornado por
     * SendTestSetAsync.
     */
    public Mono<DianStatusZipResponse> getStatusZip(
            String trackId) {

        return Mono.fromCallable(
                () -> prepareSignedStatusZipSoap(trackId)
        )
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(this::sendStatusZipSoap);
    }

    /**
     * Prepara y firma el SOAP de GetStatusZip.
     */
    private String prepareSignedStatusZipSoap(
            String trackId) throws Exception {

        if (trackId == null || trackId.isBlank()) {
            throw new IllegalArgumentException(
                    "El ZipKey o trackId es obligatorio");
        }

        String soapXml = buildStatusZipSoapRequest(trackId);

        String signedSoap = wsSecuritySigner.sign(soapXml);

        System.out.println(
                "SOAP GetStatusZip firmado correctamente.");

        System.out.println(
                "TrackId: " + trackId);

        return signedSoap;
    }

    /**
     * Construye el SOAP 1.2 para GetStatusZip.
     */
    private String buildStatusZipSoapRequest(
            String trackId) throws Exception {

        StringWriter stringWriter = new StringWriter();

        XMLOutputFactory factory =
                XMLOutputFactory.newFactory();

        XMLStreamWriter writer =
                factory.createXMLStreamWriter(stringWriter);

        writer.writeStartDocument("UTF-8", "1.0");

        // Envelope
        writer.writeStartElement("s", "Envelope", SOAP_NS);

        writer.writeNamespace("s", SOAP_NS);
        writer.writeNamespace("a", WSA_NS);
        writer.writeNamespace("wcf", WCF_NS);

        // Header
        writer.writeStartElement("s", "Header", SOAP_NS);

        // Action
        writer.writeStartElement("a", "Action", WSA_NS);

        writer.writeAttribute(
                "s", SOAP_NS, "mustUnderstand", "1");

        writer.writeCharacters(STATUS_ZIP_SOAP_ACTION);

        writer.writeEndElement();

        // To
        writer.writeStartElement("a", "To", WSA_NS);

        writer.writeAttribute(
                "s", SOAP_NS, "mustUnderstand", "1");

        writer.writeCharacters(dianUrl.toString());

        writer.writeEndElement();

        writer.writeEndElement();

        // Body
        writer.writeStartElement("s", "Body", SOAP_NS);

        writer.writeStartElement(
                "wcf", "GetStatusZip", WCF_NS);

        writer.writeStartElement(
                "wcf", "trackId", WCF_NS);

        writer.writeCharacters(trackId);

        writer.writeEndElement();

        writer.writeEndElement();

        writer.writeEndElement();

        writer.writeEndElement();

        writer.writeEndDocument();

        writer.flush();
        writer.close();

        return stringWriter.toString();
    }

    /**
     * Envía el SOAP firmado de GetStatusZip.
     */
    private Mono<DianStatusZipResponse> sendStatusZipSoap(
            String signedSoap) {

        MediaType soapContentType =
                MediaType.parseMediaType(
                        "application/soap+xml; charset=UTF-8; action=\""
                        + STATUS_ZIP_SOAP_ACTION + "\"");

        return webClient.post()
                .uri(dianUrl)
                .header(
                        HttpHeaders.CONTENT_TYPE,
                        soapContentType.toString())
                .header(
                        HttpHeaders.ACCEPT,
                        "application/soap+xml")
                .bodyValue(signedSoap)
                .exchangeToMono(response ->
                    response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(responseXml -> {

                            if (!response.statusCode()
                                    .is2xxSuccessful()) {

                                return Mono.error(
                                    new IllegalStateException(
                                        "Error HTTP DIAN GetStatusZip: "
                                        + response.statusCode()
                                        + ". Respuesta: "
                                        + responseXml
                                    )
                                );
                            }

                            if (responseXml.isBlank()) {
                                return Mono.error(
                                    new IllegalStateException(
                                        "DIAN respondió sin contenido "
                                        + "en GetStatusZip"
                                    )
                                );
                            }

                            try {

                                DianStatusZipResponse result =
                                        parseStatusZipResponse(
                                                responseXml);

                                System.out.println(
                                        "Respuesta GetStatusZip recibida.");

                                System.out.println(
                                        "Documentos encontrados: "
                                        + result.documents().size());

                                return Mono.just(result);

                            } catch (Exception e) {

                                return Mono.error(
                                    new IllegalStateException(
                                        "No se pudo interpretar la "
                                        + "respuesta GetStatusZip de DIAN",
                                        e)
                                );
                            }
                        })
                );
    }

    /**
     * Interpreta GetStatusZipResponse.
     */
    private DianStatusZipResponse parseStatusZipResponse(
            String responseXml) throws Exception {

        Document document = parseXml(responseXml);

        Element root = document.getDocumentElement();

        // Detectar SOAP Fault.
        Element fault = findFirstElement(root, "Fault");

        if (fault != null) {

            String message = findText(fault, "Text");

            if (message == null || message.isBlank()) {
                message = findText(fault, "faultstring");
            }

            throw new IllegalStateException(
                    "SOAP Fault DIAN GetStatusZip: "
                    + (message == null
                        ? "Error SOAP no especificado"
                        : message));
        }

        Element result = findFirstElement(
                root,
                "GetStatusZipResult");

        if (result == null) {
            throw new IllegalStateException(
                    "No se encontró GetStatusZipResult");
        }

        List<DianDocumentStatus> documents =
                new ArrayList<>();

        // Normalmente DIAN retorna uno o varios DianResponse.
        List<Element> responseElements =
                findElements(result, "DianResponse");

        // Compatibilidad si el resultado contiene directamente
        // los campos de un DianResponse.
        if (responseElements.isEmpty()
                && findFirstElement(result, "StatusCode") != null) {

            responseElements = List.of(result);
        }

        for (Element item : responseElements) {

            Boolean isValid = parseNullableBoolean(
                    findText(item, "IsValid"));

            String statusCode =
                    findText(item, "StatusCode");

            String statusDescription =
                    findText(item, "StatusDescription");

            String statusMessage =
                    findText(item, "StatusMessage");

            String xmlDocumentKey =
                    findText(item, "XmlDocumentKey");

            String xmlFileName =
                    findText(item, "XmlFileName");

            String xmlBase64Bytes =
                    findText(item, "XmlBase64Bytes");

            List<String> errors = new ArrayList<>();

            // ErrorMessage puede venir como colección de string.
            List<Element> errorElements =
                    findElements(item, "ErrorMessage");

            for (Element errorElement : errorElements) {

                if (isNil(errorElement)) {
                    continue;
                }

                List<Element> stringElements =
                        findElements(errorElement, "string");

                if (!stringElements.isEmpty()) {

                    for (Element stringElement : stringElements) {

                        String errorText =
                                stringElement.getTextContent();

                        if (errorText != null
                                && !errorText.isBlank()) {

                            errors.add(errorText.trim());
                        }
                    }

                } else {

                    String errorText =
                            errorElement.getTextContent();

                    if (errorText != null
                            && !errorText.isBlank()) {

                        errors.add(errorText.trim());
                    }
                }
            }

            documents.add(
                new DianDocumentStatus(
                    isValid,
                    statusCode,
                    statusDescription,
                    statusMessage,
                    List.copyOf(errors),
                    xmlDocumentKey,
                    xmlFileName,
                    xmlBase64Bytes
                )
            );
        }

        return new DianStatusZipResponse(
                List.copyOf(documents),
                responseXml);
    }

    /**
     * Convierte el texto de IsValid a Boolean.
     */
    private Boolean parseNullableBoolean(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        if ("true".equalsIgnoreCase(value)
                || "1".equals(value)) {
            return Boolean.TRUE;
        }

        if ("false".equalsIgnoreCase(value)
                || "0".equals(value)) {
            return Boolean.FALSE;
        }

        return null;
    }

    // =========================================================
    // 3. UTILIDADES XML
    // =========================================================

    /**
     * Analiza XML con protección XXE.
     */
    private Document parseXml(String xml) throws Exception {

        DocumentBuilderFactory factory =
                DocumentBuilderFactory.newInstance();

        factory.setNamespaceAware(true);

        factory.setXIncludeAware(false);

        factory.setExpandEntityReferences(false);

        factory.setFeature(
                "http://apache.org/xml/features/disallow-doctype-decl",
                true);

        factory.setFeature(
                "http://xml.org/sax/features/external-general-entities",
                false);

        factory.setFeature(
                "http://xml.org/sax/features/external-parameter-entities",
                false);

        factory.setFeature(
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
                false);

        factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_DTD,
                "");

        factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_SCHEMA,
                "");

        DocumentBuilder builder =
                factory.newDocumentBuilder();

        builder.setEntityResolver((publicId, systemId) -> {
            throw new org.xml.sax.SAXException(
                    "No se permiten entidades externas");
        });

        try (ByteArrayInputStream input =
                new ByteArrayInputStream(
                        xml.getBytes(StandardCharsets.UTF_8))) {

            return builder.parse(input);
        }
    }

    /**
     * Busca el primer elemento por nombre local.
     */
    private Element findFirstElement(
            Element parent,
            String localName) {

        NodeList nodes =
                parent.getElementsByTagName("*");

        for (int i = 0; i < nodes.getLength(); i++) {

            Node node = nodes.item(i);

            if (node instanceof Element element) {

                if (localName.equalsIgnoreCase(
                        element.getLocalName())) {

                    return element;
                }
            }
        }

        return null;
    }

    /**
     * Busca todos los elementos con el mismo nombre local.
     */
    private List<Element> findElements(
            Element parent,
            String localName) {

        List<Element> result = new ArrayList<>();

        NodeList nodes =
                parent.getElementsByTagName("*");

        for (int i = 0; i < nodes.getLength(); i++) {

            Node node = nodes.item(i);

            if (node instanceof Element element) {

                if (localName.equalsIgnoreCase(
                        element.getLocalName())) {

                    result.add(element);
                }
            }
        }

        return result;
    }

    /**
     * Obtiene el texto de un elemento.
     */
    private String findText(
            Element parent,
            String localName) {

        Element element =
                findFirstElement(parent, localName);

        if (element == null || isNil(element)) {
            return null;
        }

        String value = element.getTextContent();

        return value == null ? null : value.trim();
    }

    /**
     * Comprueba xsi:nil.
     */
    private boolean isNil(Element element) {

        String nil =
                element.getAttributeNS(XSI_NS, "nil");

        return "true".equalsIgnoreCase(nil)
                || "1".equals(nil);
    }

    // =========================================================
    // 4. DTOs / RECORDS
    // =========================================================

    /**
     * Resultado de SendTestSetAsync.
     */
    public record DianSendTestSetResponse(
            String zipKey,
            List<DianInitialError> errors,
            String rawSoapResponse) {

        public boolean queued() {
            return zipKey != null && !zipKey.isBlank();
        }

        public boolean hasInitialErrors() {
            return errors != null && !errors.isEmpty();
        }
    }

    /**
     * Error de validación inicial del ZIP.
     */
    public record DianInitialError(
            String documentKey,
            String processedMessage,
            String xmlFileName,
            String senderCode,
            String success) {
    }

    /**
     * Resultado de GetStatusZip.
     */
    public record DianStatusZipResponse(
            List<DianDocumentStatus> documents,
            String rawSoapResponse) {

        public boolean hasDocuments() {
            return documents != null && !documents.isEmpty();
        }

        public boolean allValid() {

            return hasDocuments()
                    && documents.stream().allMatch(
                            document ->
                                    Boolean.TRUE.equals(
                                            document.isValid()));
        }
    }

    /**
     * Estado individual de cada documento procesado por DIAN.
     */
    public record DianDocumentStatus(
            Boolean isValid,
            String statusCode,
            String statusDescription,
            String statusMessage,
            List<String> errors,
            String xmlDocumentKey,
            String xmlFileName,
            String xmlBase64Bytes) {

        public boolean hasErrors() {
            return errors != null && !errors.isEmpty();
        }

        public boolean isAuthorized() {
            return Boolean.TRUE.equals(isValid);
        }

        public boolean hasApplicationResponse() {
            return xmlBase64Bytes != null
                    && !xmlBase64Bytes.isBlank();
        }
    }
}
