
package com.solintech.facturador.util;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import javax.xml.crypto.dsig.Reference;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.apache.wss4j.common.WSEncryptionPart;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.message.WSSecHeader;
import org.apache.wss4j.dom.message.WSSecSignature;
import org.apache.wss4j.dom.message.WSSecTimestamp;
import org.apache.xml.security.Init;
import org.apache.xml.security.signature.XMLSignature;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.solintech.facturador.service.DianCertificateService;

@Service
public class DianWsSecuritySigner {

    private static final String SOAP_NS =
            "http://www.w3.org/2003/05/soap-envelope";

    private static final String WSA_NS =
            "http://www.w3.org/2005/08/addressing";

    private static final String WSU_NS =
            "http://docs.oasis-open.org/wss/2004/01/"
            + "oasis-200401-wss-wssecurity-utility-1.0.xsd";

    private static final String DS_NS =
            "http://www.w3.org/2000/09/xmldsig#";

    private static final String XMLNS_NS =
            "http://www.w3.org/2000/xmlns/";

    private final DianCertificateService certificateService;

    @Value("${dian.security.timestamp-ttl:300}")
    private int timestampTtl;

    public DianWsSecuritySigner(
            DianCertificateService certificateService) {

        this.certificateService = certificateService;
    }

    static {
        Init.init();
    }

    /**
     * Firma el SOAP utilizando WS-Security.
     *
     * Orden del Security Header:
     *
     * 1. BinarySecurityToken
     * 2. Timestamp
     * 3. Signature
     *
     * Referencias firmadas:
     *
     * 1. wsu:Timestamp
     * 2. wsa:To
     */
    public String sign(String soapXml) throws Exception {

        if (soapXml == null || soapXml.isBlank()) {
            throw new IllegalArgumentException(
                    "El mensaje SOAP no puede estar vacío.");
        }

        if (timestampTtl <= 0) {
            throw new IllegalStateException(
                    "El tiempo de vida del Timestamp debe ser mayor que cero.");
        }

        Document document = parseXml(soapXml);

        Element envelope = document.getDocumentElement();

        if (!SOAP_NS.equals(envelope.getNamespaceURI())
                || !"Envelope".equals(envelope.getLocalName())) {

            throw new IllegalArgumentException(
                    "El documento no contiene un SOAP Envelope 1.2 válido.");
        }

        // Obtener Body.
        Element body = findDirectChild(
                envelope,
                SOAP_NS,
                "Body");

        if (body == null) {
            throw new IllegalStateException(
                    "No se encontró SOAP Body.");
        }

        // Obtener Header.
        Element header = findDirectChild(
                envelope,
                SOAP_NS,
                "Header");

        if (header == null) {

            header = document.createElementNS(
                    SOAP_NS,
                    "s:Header");

            envelope.insertBefore(header, body);
        }

        // Obtener WS-Addressing To.
        Element to = findElement(
                header,
                WSA_NS,
                "To");

        if (to == null || to.getTextContent().isBlank()) {
            throw new IllegalStateException(
                    "No se encontró un wsa:To válido.");
        }

        // Validar Action.
        Element action = findElement(
                header,
                WSA_NS,
                "Action");

        if (action == null || action.getTextContent().isBlank()) {
            throw new IllegalStateException(
                    "No se encontró un wsa:Action válido.");
        }

        // Identificador de To.
        ensureWsuId(to);

        // Crear Security Header.
        WSSecHeader securityHeader =
                new WSSecHeader(document);

        securityHeader.insertSecurityHeader();

        /*
         * PASO 1:
         * Crear Timestamp ANTES de la firma.
         */
        WSSecTimestamp timestamp =
                new WSSecTimestamp(securityHeader);

        timestamp.setTimeToLive(timestampTtl);

        timestamp.build();

        Element timestampElement = timestamp.getElement();

        if (timestampElement == null) {
            throw new IllegalStateException(
                    "No se pudo construir WS-Security Timestamp.");
        }

        registrarWsuIds(document);

        /*
         * PASO 2:
         * Preparar la firma digital.
         */
        WSSecSignature signature =
                new WSSecSignature(securityHeader);

        signature.setUserInfo(
                certificateService.getAlias(),
                certificateService.getPrivateKeyPassword());

        /*
         * Referencia directa al BinarySecurityToken.
         */
        signature.setKeyIdentifierType(
                WSConstants.BST_DIRECT_REFERENCE);

        signature.setSignatureAlgorithm(
                WSConstants.RSA_SHA256);

        signature.setDigestAlgo(
                WSConstants.SHA256);

        signature.setSigCanonicalization(
                WSConstants.C14N_EXCL_OMIT_COMMENTS);

        /*
         * PASO 3:
         * Preparar los datos criptográficos.
         */
        signature.prepare(
                certificateService.getCrypto());

        /*
         * PASO 4:
         * Definir las referencias que se van a firmar.
         */
        WSEncryptionPart timestampPart =
                new WSEncryptionPart(
                        "Timestamp",
                        WSU_NS,
                        "Element");

        WSEncryptionPart toPart =
                new WSEncryptionPart(
                        "To",
                        WSA_NS,
                        "Element");

        List<Reference> references =
                signature.addReferencesToSign(
                        List.of(timestampPart, toPart));

        if (references == null || references.size() != 2) {
            throw new IllegalStateException(
                    "No se pudieron generar las dos referencias WS-Security.");
        }

        /*
         * PASO 5:
         * Calcular la firma SIN anteponer Signature.
         *
         * Esto permite controlar el orden del Security Header.
         */
        signature.computeSignature(
                references,
                false,
                null);

        /*
         * PASO 6:
         * Insertar BinarySecurityToken al inicio.
         *
         * Resultado:
         * BinarySecurityToken
         * Timestamp
         * Signature
         */
        signature.prependBSTElementToHeader();

        /*
         * PASO 7:
         * Registrar identificadores WSU en DOM.
         */
        registrarWsuIds(document);

        /*
         * PASO 8:
         * Validar firma sobre el DOM original.
         */
        boolean validAfterCompute =
                validateDocument(document);

        System.out.println(
                "VALIDACIÓN WS-SECURITY ANTES DE SERIALIZAR: "
                + validAfterCompute);

        if (!validAfterCompute) {
            throw new IllegalStateException(
                    "La firma WS-Security no es válida en el DOM original.");
        }

        /*
         * PASO 9:
         * Serializar el SOAP sin indentación.
         */
        String signedSoap =
                documentToString(document);

        /*
         * PASO 10:
         * Validar nuevamente después de serializar.
         */
        boolean validAfterSerialization =
                validateSerializedSoap(signedSoap);

        System.out.println(
                "VALIDACIÓN WS-SECURITY DESPUÉS DE SERIALIZAR: "
                + validAfterSerialization);

        if (!validAfterSerialization) {
            throw new IllegalStateException(
                    "La firma WS-Security dejó de ser válida "
                    + "después de serializar el SOAP.");
        }

        System.out.println(
                "SOAP firmado y validado correctamente.");

        return signedSoap;
    }

    /**
     * Garantiza que un elemento tenga wsu:Id.
     */
    private void ensureWsuId(Element element) {

        element.setAttributeNS(
                XMLNS_NS,
                "xmlns:wsu",
                WSU_NS);

        String id = element.getAttributeNS(
                WSU_NS,
                "Id");

        if (id == null || id.isBlank()) {

            id = "id-" + UUID.randomUUID();

            element.setAttributeNS(
                    WSU_NS,
                    "wsu:Id",
                    id);
        }

        element.setIdAttributeNS(
                WSU_NS,
                "Id",
                true);
    }

    /**
     * Registra los atributos wsu:Id como identificadores DOM.
     *
     * Es necesario volver a hacerlo después de parsear
     * el XML serializado.
     */
    private void registrarWsuIds(Document document) {

        NodeList elements =
                document.getElementsByTagNameNS("*", "*");

        for (int i = 0; i < elements.getLength(); i++) {

            Node node = elements.item(i);

            if (!(node instanceof Element element)) {
                continue;
            }

            if (element.hasAttributeNS(WSU_NS, "Id")) {

                element.setIdAttributeNS(
                        WSU_NS,
                        "Id",
                        true);
            }
        }
    }

    /**
     * Valida la firma XMLDSig usando el certificado público.
     */
    private boolean validateDocument(
            Document document) throws Exception {

        NodeList signatureNodes =
                document.getElementsByTagNameNS(
                        DS_NS,
                        "Signature");

        if (signatureNodes.getLength() != 1) {
            throw new IllegalStateException(
                    "Se esperaba exactamente una firma XMLDSig.");
        }

        Element signatureElement =
                (Element) signatureNodes.item(0);

        XMLSignature xmlSignature =
                new XMLSignature(
                        signatureElement,
                        "");

        return xmlSignature.checkSignatureValue(
                certificateService.getCertificate());
    }

    /**
     * Valida el SOAP después de serializarlo.
     */
    private boolean validateSerializedSoap(
            String soapXml) throws Exception {

        Document parsedDocument =
                parseXml(soapXml);

        Element envelope =
                parsedDocument.getDocumentElement();

        Element header = findDirectChild(
                envelope,
                SOAP_NS,
                "Header");

        if (header == null) {
            throw new IllegalStateException(
                    "No se encontró SOAP Header después de serializar.");
        }

        Element to = findElement(
                header,
                WSA_NS,
                "To");

        Element timestamp = findElement(
                header,
                WSU_NS,
                "Timestamp");

        if (to == null) {
            throw new IllegalStateException(
                    "No se encontró wsa:To después de serializar.");
        }

        if (timestamp == null) {
            throw new IllegalStateException(
                    "No se encontró wsu:Timestamp después de serializar.");
        }

        if (!to.hasAttributeNS(WSU_NS, "Id")) {
            throw new IllegalStateException(
                    "wsa:To no conserva su wsu:Id.");
        }

        if (!timestamp.hasAttributeNS(WSU_NS, "Id")) {
            throw new IllegalStateException(
                    "Timestamp no conserva su wsu:Id.");
        }

        registrarWsuIds(parsedDocument);

        return validateDocument(parsedDocument);
    }

    /**
     * Analiza XML con protección contra XXE.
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

        Document document;

        try (ByteArrayInputStream input =
                     new ByteArrayInputStream(
                             xml.getBytes(StandardCharsets.UTF_8))) {

            document = factory.newDocumentBuilder().parse(input);
        }

        return document;
    }

    /**
     * Busca un hijo directo por namespace y nombre local.
     */
    private Element findDirectChild(
            Element parent,
            String namespace,
            String localName) {

        NodeList children =
                parent.getChildNodes();

        for (int i = 0; i < children.getLength(); i++) {

            Node node = children.item(i);

            if (node instanceof Element element) {

                if (namespace.equals(element.getNamespaceURI())
                        && localName.equals(element.getLocalName())) {

                    return element;
                }
            }
        }

        return null;
    }

    /**
     * Busca un elemento descendiente por namespace
     * y nombre local.
     */
    private Element findElement(
            Element parent,
            String namespace,
            String localName) {

        NodeList nodes =
                parent.getElementsByTagNameNS(
                        namespace,
                        localName);

        if (nodes.getLength() == 0) {
            return null;
        }

        if (nodes.getLength() > 1) {
            throw new IllegalStateException(
                    "Se encontró más de un elemento: " + localName);
        }

        return (Element) nodes.item(0);
    }

    /**
     * Convierte DOM a XML String sin aplicar indentación.
     */
    private String documentToString(
            Document document) throws Exception {

        TransformerFactory factory =
                TransformerFactory.newInstance();

        factory.setFeature(
                javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING,
                true);

        Transformer transformer =
                factory.newTransformer();

        transformer.setOutputProperty(
                OutputKeys.ENCODING,
                "UTF-8");

        transformer.setOutputProperty(
                OutputKeys.OMIT_XML_DECLARATION,
                "no");

        transformer.setOutputProperty(
                OutputKeys.INDENT,
                "no");

        StringWriter writer =
                new StringWriter();

        transformer.transform(
                new DOMSource(document),
                new StreamResult(writer));

        return writer.toString();
    }
}

