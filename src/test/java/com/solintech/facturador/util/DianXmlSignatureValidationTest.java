
package com.solintech.facturador.util;

import java.io.File;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Base64;

import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.xml.security.Init;
import org.apache.xml.security.signature.XMLSignature;
import org.apache.xml.security.utils.IdResolver;
import org.junit.jupiter.api.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import static org.junit.jupiter.api.Assertions.*;

class DianXmlSignatureValidationTest {

    private static final String WSU_NS =
        "http://docs.oasis-open.org/wss/2004/01/" +
        "oasis-200401-wss-wssecurity-utility-1.0.xsd";

    private static final String DS_NS =
        "http://www.w3.org/2000/09/xmldsig#";

    private static final String WSSE_NS =
        "http://docs.oasis-open.org/wss/2004/01/" +
        "oasis-200401-wss-wssecurity-secext-1.0.xsd";

    private static final String SOAP_NS =
        "http://www.w3.org/2003/05/soap-envelope";

    private static final String WSA_NS =
        "http://www.w3.org/2005/08/addressing";

    @Test
    void validarFirmaSoap() throws Exception {

        Init.init();

        // 1. Cargar XML
        File xmlFile = new File("xml/soap-firmado.xml");

        assertTrue(xmlFile.exists(),
            "No existe el archivo: " + xmlFile.getAbsolutePath());

        System.out.println("Archivo: " + xmlFile.getAbsolutePath());
        System.out.println("Tamaño: " + xmlFile.length());
        System.out.println("Última modificación: " + xmlFile.lastModified());

        DocumentBuilderFactory factory =
            DocumentBuilderFactory.newInstance();

        factory.setNamespaceAware(true);
        factory.setFeature(
            "http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature(
            "http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature(
            "http://xml.org/sax/features/external-parameter-entities", false);

        Document document =
            factory.newDocumentBuilder().parse(xmlFile);

        // 2. Obtener Body y To
        Element body = (Element) document
            .getElementsByTagNameNS(SOAP_NS, "Body").item(0);

        Element to = (Element) document
            .getElementsByTagNameNS(WSA_NS, "To").item(0);

        assertNotNull(body, "No existe SOAP Body");
        assertNotNull(to, "No existe wsa:To");

        // 3. Registrar IDs en DOM y Santuario
        String bodyId = body.getAttributeNS(WSU_NS, "Id");
        String toId = to.getAttributeNS(WSU_NS, "Id");

        assertFalse(bodyId.isBlank(), "Body no tiene wsu:Id");
        assertFalse(toId.isBlank(), "To no tiene wsu:Id");

        body.setIdAttributeNS(WSU_NS, "Id", true);
        to.setIdAttributeNS(WSU_NS, "Id", true);


        System.out.println("Body ID: " + bodyId);
        System.out.println("To ID: " + toId);

        // 4. Obtener firma
        Element signatureElement = (Element) document
            .getElementsByTagNameNS(DS_NS, "Signature").item(0);

        assertNotNull(signatureElement, "No existe ds:Signature");

        // 5. Obtener certificado
        Element token = (Element) document
            .getElementsByTagNameNS(WSSE_NS, "BinarySecurityToken").item(0);

        assertNotNull(token, "No existe BinarySecurityToken");

        byte[] certificateBytes =
            Base64.getMimeDecoder().decode(token.getTextContent());

        CertificateFactory certificateFactory =
            CertificateFactory.getInstance("X.509");

        X509Certificate certificate =
            (X509Certificate) certificateFactory.generateCertificate(
                new ByteArrayInputStream(certificateBytes));

        System.out.println("Certificado: " +
            certificate.getSubjectX500Principal());

        // 6. Crear objeto XMLSignature
        XMLSignature signature =
            new XMLSignature(signatureElement, "");

        // 7. Validar cada DigestValue individualmente
        int references = signature.getSignedInfo().getLength();

        System.out.println("\nCantidad de referencias: " + references);


        boolean allReferencesValid =
        	    signature.getSignedInfo().verify(false);

        	System.out.println(
        	    "Resultado validación de referencias: " + allReferencesValid
        	);

        // 8. Validar firma completa
        boolean valid =
            signature.checkSignatureValue(certificate);

        System.out.println("\nDigest de todas las referencias: "
            + allReferencesValid);

        System.out.println("Resultado XMLDSig completo: " + valid);

        assertTrue(allReferencesValid,
            "Uno o más DigestValue son incorrectos");

        assertTrue(valid,
            "La firma XMLDSig completa no es válida");
    }
}
