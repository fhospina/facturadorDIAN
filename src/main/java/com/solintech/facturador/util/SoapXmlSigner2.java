package com.solintech.facturador.util;

import org.apache.xml.security.signature.XMLSignature;
import org.apache.xml.security.transforms.Transforms;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.StringWriter;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.TimeZone;
import java.util.UUID;

public class SoapXmlSigner2 {
    
    static {
        org.apache.xml.security.Init.init();
    }
    
    /**
     * Firma SOAP según especificaciones DIAN
     */
    public static String firmarSoapDIAN(
            String soapXml, 
            String certificadoPath, 
            String password,
            String nit,
            String softwareId
        ) throws Exception {
            
        org.apache.xml.security.Init.init();
        
        // 1. Cargar certificado
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(certificadoPath)) {
            keyStore.load(fis, password.toCharArray());
        }
        
        String alias = keyStore.aliases().nextElement();
        PrivateKey privateKey = (PrivateKey) keyStore.getKey(alias, password.toCharArray());
        X509Certificate certificate = (X509Certificate) keyStore.getCertificate(alias);
        
        System.out.println("╔════════════════════════════════════════════════╗");
        System.out.println("║  INFORMACIÓN DEL CERTIFICADO                  ║");
        System.out.println("╚════════════════════════════════════════════════╝");
        System.out.println();
        System.out.println("📜 Subject:");
        System.out.println("   " + certificate.getSubjectX500Principal().getName());
        System.out.println("📜 Subject 2:");
        System.out.println("   " + certificate.getSubjectDN().getName());
        System.out.println();
        System.out.println("🏢 Emisor:");
        System.out.println("   " + certificate.getIssuerX500Principal().getName());
        System.out.println();
        System.out.println("📅 Válido desde: " + certificate.getNotBefore());
        System.out.println("📅 Válido hasta: " + certificate.getNotAfter());
        System.out.println();
        System.out.println("🔢 Número de serie: " + certificate.getSerialNumber());
        System.out.println();
        
        // Verificar NIT en el Subject
        String subject = certificate.getSubjectX500Principal().getName();
        if (subject.contains("900344301")) {
            System.out.println("✅ El certificado contiene tu NIT: 900344301");
        } else {
            System.out.println("❌ ADVERTENCIA: El certificado NO contiene tu NIT");
            System.out.println("   Esto causará rechazo en la DIAN");
        }
        System.out.println("📜 Certificado:");
        System.out.println("   Subject: " + certificate.getSubjectX500Principal().getName());
        System.out.println("   Válido hasta: " + certificate.getNotAfter());
        System.out.println();
        
        // 2. Parsear XML
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        DocumentBuilder db = dbf.newDocumentBuilder();
        Document doc = db.parse(new ByteArrayInputStream(soapXml.getBytes("UTF-8")));
        
        // 3. Obtener elementos
        Element soapEnvelope = doc.getDocumentElement();
        Element soapBody = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope", 
            "Body"
        ).item(0);
        
        Element soapHeader = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "Header"
        ).item(0);
        
        if (soapHeader == null) {
            soapHeader = doc.createElementNS("http://www.w3.org/2003/05/soap-envelope", "soap12:Header");
            soapEnvelope.insertBefore(soapHeader, soapBody);
        }
        
        // 4. Declarar namespaces en el Header para que estén disponibles
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:wsse", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd");
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:wsu", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd");
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:ds", 
            "http://www.w3.org/2000/09/xmldsig#");
        
        // 5. Crear Security header
        Element security = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Security"
        );
        security.setAttributeNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "soap12:mustUnderstand",
            "1"
        );
        soapHeader.appendChild(security);
        
        // 6. Crear Timestamp (PRIMERO)
        String timestampId = "TS-" + UUID.randomUUID().toString();
        Element timestamp = createTimestamp(doc, timestampId);
        security.appendChild(timestamp);
        
        // 7. Crear UsernameToken (SEGUNDO) - CON NIT Y SOFTWARE ID
        String usernameTokenId = "UsernameToken-" + UUID.randomUUID().toString();
        Element usernameToken = createUsernameToken(doc, usernameTokenId, nit, softwareId);
        security.appendChild(usernameToken);
        
        // 8. Crear BinarySecurityToken (TERCERO) - CERTIFICADO COMPLETO
        String binaryTokenId = "X509Token-" + UUID.randomUUID().toString();
        Element binarySecurityToken = createBinarySecurityToken(doc, binaryTokenId, certificate);
        security.appendChild(binarySecurityToken);
        
        // 9. Asignar ID al Body
        String bodyId = "Body-" + UUID.randomUUID().toString();
        soapBody.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            bodyId
        );
        soapBody.setIdAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "Id",
            true
        );
        
        // Verificar que el ID se registró correctamente
        if (doc.getElementById(bodyId) == null) {
            System.out.println("⚠️ El ID Body no se pudo registrar automáticamente");
            Attr idAttr = soapBody.getAttributeNodeNS(
                "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd", 
                "Id"
            );
            if (idAttr != null) {
                org.apache.xml.security.utils.IdResolver.registerElementById(soapBody, idAttr);
                System.out.println("✅ ID Body registrado manualmente con IdResolver");
            }
        } else {
            System.out.println("✅ ID registrado correctamente: " + bodyId);
        }
        
        // 10. Crear Signature (CUARTO)
        String signatureId = "Signature-" + UUID.randomUUID().toString();
        XMLSignature signature = new XMLSignature(
            doc,
            "",
            XMLSignature.ALGO_ID_SIGNATURE_RSA_SHA256,
            org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS
        );
        signature.setId(signatureId);
        security.appendChild(signature.getElement());
        
        // 11. Agregar referencias
        // ✅ REFERENCIA AL BODY - CON TRANSFORMS (ENVELOPED + C14N)
        Transforms transformsBody = new Transforms(doc);
        transformsBody.addTransform(Transforms.TRANSFORM_ENVELOPED_SIGNATURE);
        transformsBody.addTransform(org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS);
        
        signature.addDocument(
            "#" + bodyId,
            transformsBody,
            "http://www.w3.org/2001/04/xmlenc#sha256"
        );
        
        // ✅ REFERENCIA AL TIMESTAMP - CON TRANSFORMS (C14N)
        Transforms transformsTimestamp = new Transforms(doc);
        transformsTimestamp.addTransform(org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS);
        
        signature.addDocument(
            "#" + timestampId,
            transformsTimestamp,
            "http://www.w3.org/2001/04/xmlenc#sha256"
        );
        
        // 12. Agregar KeyInfo con referencia al BinarySecurityToken
        Element keyInfo = doc.createElementNS("http://www.w3.org/2000/09/xmldsig#", "ds:KeyInfo");
        
        Element securityTokenReference = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:SecurityTokenReference"
        );
        
        Element reference = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Reference"
        );
        reference.setAttribute("URI", "#" + binaryTokenId);
        reference.setAttribute("ValueType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");
        
        securityTokenReference.appendChild(reference);
        keyInfo.appendChild(securityTokenReference);
        signature.getElement().appendChild(keyInfo);
        
        // 13. Firmar
        signature.sign(privateKey);
        
        // 14. Validar firma localmente
        boolean firmaValida = signature.checkSignatureValue(certificate);
        System.out.println("✅ Firma válida localmente: " + firmaValida);
        
        if (firmaValida) {
            System.out.println("✅ La firma es correcta.");
        } else {
            System.out.println("❌ La firma NO es válida. Revisar configuración.");
        }
        
        // 15. Convertir a String
        TransformerFactory tf = TransformerFactory.newInstance();
        Transformer transformer = tf.newTransformer();
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION, "no");
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.INDENT, "no");
        
        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(doc), new StreamResult(writer));
        String xmlSoapFirmado = writer.toString().replace("&#13;", "");
        
        System.out.println("🔍 SOAP XML generado:");
        System.out.println(xmlSoapFirmado);
        
        return xmlSoapFirmado;
    }


    private static Element createBinarySecurityToken(Document doc, String id, X509Certificate certificate) 
            throws Exception {
        Element token = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:BinarySecurityToken"
        );
        
        token.setAttribute("EncodingType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary");
        token.setAttribute("ValueType",
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");
        token.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            id
        );
        
        String certBase64 = Base64.getEncoder().encodeToString(certificate.getEncoded());
        token.setTextContent(certBase64);
        
        return token;
    }
    
    public static String firmarSoapDIANBK(
        String soapXml, 
        String certificadoPath, 
        String password,
        String nit,
        String softwareId
    ) throws Exception {
        
        // 1. Cargar certificado
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(certificadoPath)) {
            keyStore.load(fis, password.toCharArray());
        }
        
        String alias = keyStore.aliases().nextElement();
        PrivateKey privateKey = (PrivateKey) keyStore.getKey(alias, password.toCharArray());
        X509Certificate certificate = (X509Certificate) keyStore.getCertificate(alias);
        
        System.out.println("📜 Certificado:");
        System.out.println("   Subject: " + certificate.getSubjectX500Principal().getName());
        System.out.println("   Válido hasta: " + certificate.getNotAfter());
        System.out.println();
        
        // 2. Parsear XML
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        DocumentBuilder db = dbf.newDocumentBuilder();
        Document doc = db.parse(new ByteArrayInputStream(soapXml.getBytes("UTF-8")));
        
        // 3. Obtener elementos
        Element soapEnvelope = doc.getDocumentElement();
        Element soapBody = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope", 
            "Body"
        ).item(0);
        
        Element soapHeader = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "Header"
        ).item(0);
        
        if (soapHeader == null) {
            soapHeader = doc.createElementNS("http://www.w3.org/2003/05/soap-envelope", "soap12:Header");
            soapEnvelope.insertBefore(soapHeader, soapBody);
        }
        
        // 4. Crear Security header
        Element security = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Security"
        );
        security.setAttributeNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "soap12:mustUnderstand",
            "1"
        );
        security.setAttributeNS(
            "http://www.w3.org/2000/xmlns/",
            "xmlns:wsse",
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"
        );
        security.setAttributeNS(
            "http://www.w3.org/2000/xmlns/",
            "xmlns:wsu",
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd"
        );
        soapHeader.appendChild(security);
        
        // 5. Crear Timestamp (PRIMERO)
        String timestampId = "TS-" + UUID.randomUUID().toString();
        Element timestamp = createTimestamp(doc, timestampId);
        security.appendChild(timestamp);
        
        // 6. Crear UsernameToken (SEGUNDO) - CON NIT Y SOFTWARE ID
        String usernameTokenId = "UsernameToken-" + UUID.randomUUID().toString();
        Element usernameToken = createUsernameToken(doc, usernameTokenId, nit, softwareId);
        security.appendChild(usernameToken);
        
        // 7. Crear BinarySecurityToken (TERCERO) - CERTIFICADO COMPLETO
        String binaryTokenId = "X509Token-" + UUID.randomUUID().toString();
        Element binarySecurityToken = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:BinarySecurityToken"
        );
        binarySecurityToken.setAttribute("EncodingType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary");
        binarySecurityToken.setAttribute("ValueType",
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");
        binarySecurityToken.setAttribute("wsu:Id", binaryTokenId);
        
        // ✅ CERTIFICADO COMPLETO (no solo la clave pública)
        String certBase64 = Base64.getEncoder().encodeToString(certificate.getEncoded());
        binarySecurityToken.setTextContent(certBase64);
        security.appendChild(binarySecurityToken);
        
        // 8. Asignar ID al Body
        String bodyId = "Body-" + UUID.randomUUID().toString();
        soapBody.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            bodyId
        );
        
        if (doc.getElementById(bodyId) != null) {
            System.out.println("✅ ID registrado correctamente: " + bodyId);
        } else {
            System.out.println("⚠️ El ID no se pudo registrar automáticamente");
            
            // Fallback: registrar manualmente
            Attr idAttr = soapBody.getAttributeNodeNS(
                "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd", 
                "Id"
            );
            if (idAttr != null) {
                org.apache.xml.security.utils.IdResolver.registerElementById(soapBody, idAttr);
                System.out.println("✅ ID Body registrado manualmente con IdResolver");
            }
        }


        // 9. Crear Signature (CUARTO)
        String signatureId = "Signature-" + UUID.randomUUID().toString();
        XMLSignature signature = new XMLSignature(
            doc,
            "",
            XMLSignature.ALGO_ID_SIGNATURE_RSA_SHA256,
            org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS
        );
        signature.setId(signatureId);
        security.appendChild(signature.getElement());
        
        // 10. Agregar referencias (Body y Timestamp)
        Transforms transforms = new Transforms(doc);
        transforms.addTransform(org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS);
        
        signature.addDocument("#" + bodyId, transforms, "http://www.w3.org/2001/04/xmlenc#sha256");
        signature.addDocument("#" + timestampId, transforms, "http://www.w3.org/2001/04/xmlenc#sha256");
        
        // 11. Agregar KeyInfo con referencia al BinarySecurityToken
        Element keyInfo = signature.getKeyInfo().getElement();
        Element securityTokenReference = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:SecurityTokenReference"
        );
        Element reference = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Reference"
        );
        reference.setAttribute("URI", "#" + binaryTokenId);
        reference.setAttribute("ValueType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");
        securityTokenReference.appendChild(reference);
        keyInfo.appendChild(securityTokenReference);
        
        // 12. Firmar
        signature.sign(privateKey);
        
        // 13. Convertir a String
        TransformerFactory tf = TransformerFactory.newInstance();
        Transformer transformer = tf.newTransformer();
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION, "no");
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
        
        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(doc), new StreamResult(writer));
        String xmlSoapFirmado = writer.toString().replace("&#13;", "");;
        System.out.println("🔍SOAP XML generado:");
        System.out.println(xmlSoapFirmado);        
        return xmlSoapFirmado;        
    }
    
    /**
     * Crea el Timestamp según especificación DIAN
     */
    private static Element createTimestamp(Document doc, String timestampId) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        dateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        
        Date now = new Date();
        Date expires = new Date(now.getTime() + 5 * 60 * 1000); // 5 minutos
        
        Element timestamp = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Timestamp"
        );
        timestamp.setAttributeNS(
                "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
                "wsu:Id",
                timestampId
            );
        //timestamp.setAttribute("wsu:Id", timestampId);

        if (doc.getElementById(timestampId) != null) {
            System.out.println("✅ ID registrado correctamente: " + timestampId);
        } else {
            System.out.println("⚠️ El ID no se pudo registrar automáticamente");
            
            // Fallback: registrar manualmente
            Attr idAttr = timestamp.getAttributeNodeNS(
                "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd", 
                "Id"
            );
            if (idAttr != null) {
                org.apache.xml.security.utils.IdResolver.registerElementById(timestamp, idAttr);
                System.out.println("✅ ID TS registrado manualmente con IdResolver");
            }
        }
        
        Element created = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Created"
        );
        created.setTextContent(dateFormat.format(now));
        timestamp.appendChild(created);
        
        Element expiresEl = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Expires"
        );
        expiresEl.setTextContent(dateFormat.format(expires));
        timestamp.appendChild(expiresEl);
        
        return timestamp;
    }
    
    /**
     * Crea el UsernameToken con NIT y Software ID
     */
    private static Element createUsernameToken(Document doc, String tokenId, String nit, String softwareId) {
        Element usernameToken = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:UsernameToken"
        );
        usernameToken.setAttribute("wsu:Id", tokenId);
        
        Element username = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Username"
        );
        username.setTextContent(nit);
        usernameToken.appendChild(username);
        
        Element password = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Password"
        );
        password.setAttribute("Type", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText");
        password.setTextContent(softwareId);
        usernameToken.appendChild(password);
        
        return usernameToken;
    }
}