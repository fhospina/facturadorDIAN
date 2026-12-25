package com.solintech.facturador.util;

import org.apache.xml.security.signature.XMLSignature;
import org.apache.xml.security.transforms.Transforms;
import org.apache.xml.security.utils.Constants;
import org.apache.xml.security.utils.ElementProxy;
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
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

public class SoapXmlSigner {
    
    static {
        // Inicializar librería de firma XML
        org.apache.xml.security.Init.init();
    }
    
    /**
     * Firma un SOAP con certificado digital
     */
    public static String firmarSoapIni(String soapXml, String certificadoPath, String password) throws Exception {
        
        // 1. Cargar el certificado P12
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(certificadoPath)) {
            keyStore.load(fis, password.toCharArray());
        }
        
        String alias = keyStore.aliases().nextElement();
        PrivateKey privateKey = (PrivateKey) keyStore.getKey(alias, password.toCharArray());
        X509Certificate certificate = (X509Certificate) keyStore.getCertificate(alias);
        
        // Verificar fechas de validez
        try {
            certificate.checkValidity();
            System.out.println("✅ Certificado válido en fecha");
        } catch (Exception e) {
            System.out.println("❌ Certificado caducado o no válido: " + e.getMessage());
        }

        // Verificar que sea para facturación electrónica (debe tener NIT)
        System.out.println("📜 Subject: " + certificate.getSubjectX500Principal().getName());
        System.out.println("📜 Emisor DIAN: " + certificate.getIssuerX500Principal().getName());
        System.out.println("📜 Certificado cargado:");
        System.out.println("   Subject: " + certificate.getSubjectX500Principal().getName());
        System.out.println("   Emisor: " + certificate.getIssuerX500Principal().getName());
        System.out.println("   Válido hasta: " + certificate.getNotAfter());
        System.out.println();
        
        // 2. Parsear el XML SOAP
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        DocumentBuilder db = dbf.newDocumentBuilder();
        Document doc = db.parse(new ByteArrayInputStream(soapXml.getBytes("UTF-8")));
        
        // 3. Obtener el Body del SOAP
        Element soapBody = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope", 
            "Body"
        ).item(0);
        
        if (soapBody == null) {
            throw new Exception("No se encontró soap12:Body en el XML");
        }
        
//
     // 4. Crear el Header si no existe
        Element soapHeader = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "Header"
        ).item(0);

        if (soapHeader == null) {
            Element envelope = doc.getDocumentElement();
            soapHeader = doc.createElementNS("http://www.w3.org/2003/05/soap-envelope", "soap12:Header");
            envelope.insertBefore(soapHeader, soapBody);
        }

        // ✅ DECLARAR TODOS LOS NAMESPACES NECESARIOS EN EL HEADER
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:wsse", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd");
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:wsu", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd");
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:soap12", 
            "http://www.w3.org/2003/05/soap-envelope");

        // 5. Crear elemento Security (ahora los namespaces ya están declarados)
        Element security = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Security"
        );

        // ✅ AHORA SÍ: establecer mustUnderstand (el namespace ya existe)
        security.setAttributeNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "soap12:mustUnderstand",
            "1"
        );
        soapHeader.appendChild(security);

        // 6. Crear BinarySecurityToken
        Element binarySecurityToken = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:BinarySecurityToken"
        );
        binarySecurityToken.setAttribute("EncodingType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary");
        binarySecurityToken.setAttribute("ValueType",
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");

        // ✅ QUITAR este setAttributeNS que causaba error y usar setAttribute normal
        binarySecurityToken.setAttribute("wsu:Id", "X509Token");  // setAttribute en lugar de setAttributeNS
        //
        // 4. Crear el Header si no existe
        security.setAttributeNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "soap12:mustUnderstand",
            "1"
        );
        soapHeader.appendChild(security);
        
        // 6. Crear BinarySecurityToken
        
        // Codificar certificado en Base64
        String certBase64 = java.util.Base64.getEncoder().encodeToString(certificate.getEncoded());
        binarySecurityToken.setTextContent(certBase64);
        security.appendChild(binarySecurityToken);
        
        // 7. Crear la firma XML
        String signatureId = "Signature-" + java.util.UUID.randomUUID().toString();
        XMLSignature signature = new XMLSignature(
            doc,
            "",
            XMLSignature.ALGO_ID_SIGNATURE_RSA_SHA256,
            org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS
        );
        signature.setId(signatureId);
        
        // 8. Agregar firma al Security
        security.appendChild(signature.getElement());
        
        // 9. Crear referencia al Body
        String bodyId = "Body-" + java.util.UUID.randomUUID().toString();
        soapBody.setAttribute("Id", bodyId);  
        soapBody.setIdAttribute("Id", true);
        /*soapBody.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            bodyId
        );*/
        
        Transforms transforms = new Transforms(doc);
        transforms.addTransform(org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS);
        
        signature.addDocument(
            "#" + bodyId,
            transforms,
            "http://www.w3.org/2001/04/xmlenc#sha256"
        );
        
        // 10. Agregar KeyInfo
        signature.addKeyInfo(certificate);
        
        // 11. Firmar
        signature.sign(privateKey);
        
        // 12. Convertir Document a String
        TransformerFactory tf = TransformerFactory.newInstance();
        Transformer transformer = tf.newTransformer();
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION, "no");
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
        
        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(doc), new StreamResult(writer));
        
        return writer.toString();
    }
    

    public static String firmarSoap(String soapXml, String certificadoPath, String password) throws Exception {
        
        org.apache.xml.security.Init.init();
        
        // 1. Cargar certificado
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(certificadoPath)) {
            keyStore.load(fis, password.toCharArray());
        }
        
        String alias = keyStore.aliases().nextElement();
        PrivateKey privateKey = (PrivateKey) keyStore.getKey(alias, password.toCharArray());
        X509Certificate certificate = (X509Certificate) keyStore.getCertificate(alias);

        //validarCertificadoDIAN(certificate);
        //verificarRequisitosEspecificosDIAN(certificate);        
        // 2. Parsear XML
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        DocumentBuilder db = dbf.newDocumentBuilder();
        Document doc = db.parse(new ByteArrayInputStream(soapXml.getBytes("UTF-8")));
        
        // 3. Obtener Body y Envelope
        Element envelope = doc.getDocumentElement();
        Element soapBody = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope", 
            "Body"
        ).item(0);
        
        // 4. Crear/obtener Header
        Element soapHeader = (Element) doc.getElementsByTagNameNS(
            "http://www.w3.org/2003/05/soap-envelope",
            "Header"
        ).item(0);
        
        if (soapHeader == null) {
            soapHeader = doc.createElementNS("http://www.w3.org/2003/05/soap-envelope", "soap12:Header");
            envelope.insertBefore(soapHeader, soapBody);
        }
        
        // 5. Declarar todos los namespaces necesarios en el Header
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:wsse", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd");
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:wsu", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd");
        soapHeader.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:ds", 
            "http://www.w3.org/2000/09/xmldsig#");
        
        // 6. Crear elemento Security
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
        
        // 7. TIMESTAMP (Requerido por DIAN) - MUY IMPORTANTE
        Element timestamp = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Timestamp"
        );
        String timestampId = "TS-" + java.util.UUID.randomUUID().toString();
        timestamp.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            timestampId
        );
        
        // Verificar que se registró correctamente
        if (doc.getElementById(timestampId) != null) {
            System.out.println("✅ ID TS registrado correctamente: " + timestampId);
        } else {
            System.out.println("⚠️ El ID ts no se pudo registrar automáticamente");
            
            // Fallback: registrar manualmente
            Attr idAttr = timestamp.getAttributeNodeNS(
                "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd", 
                "Id"
            );
            if (idAttr != null) {
                org.apache.xml.security.utils.IdResolver.registerElementById(timestamp, idAttr);
                System.out.println("✅ ID registrado manualmente con IdResolver");
            }
        }

        // Formato de hora: 2025-02-26T15:30:00Z
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        String created = sdf.format(new Date());
        
        // Created: ahora
        Element createdElem = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Created"
        );
        createdElem.setTextContent(created);
        timestamp.appendChild(createdElem);
        
        // Expires: ahora + 5 minutos
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.add(Calendar.MINUTE, 5);
        String expires = sdf.format(cal.getTime());
        
        Element expiresElem = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Expires"
        );
        expiresElem.setTextContent(expires);
        timestamp.appendChild(expiresElem);
        
        Element usernameToken = doc.createElementNS(
                "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
                "wsse:UsernameToken"
            );

        String tokenUsernameId = "UsernameToken-" + java.util.UUID.randomUUID().toString();
        usernameToken.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            tokenUsernameId
        );
        
            // Crear el elemento Username con el ID del software
        Element username = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Username"
        );
        username.setTextContent("36dfed8b-931d-45d7-bd8d-580663bb69e8"); // Aquí va el ID que encontraste

     // Password con el Software PIN
        Element softwarePin = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Password"
        );
        softwarePin.setTextContent("21179");
        usernameToken.appendChild(username);
        usernameToken.appendChild(softwarePin);

        //security.appendChild(timestamp);
        
        // 8. BinarySecurityToken (debe ir DESPUÉS del timestamp pero ANTES de la firma)
        String tokenId = "X509Token-" + java.util.UUID.randomUUID().toString();
        Element binarySecurityToken = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:BinarySecurityToken"
        );
        binarySecurityToken.setAttribute("EncodingType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary");
        //binarySecurityToken.setAttribute("ValueType",
        //    "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");
        binarySecurityToken.setAttribute("ValueType",
        	  "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509PKIPathv1");

        binarySecurityToken.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            tokenId
        );
        
        //String certBase64 = java.util.Base64.getEncoder().encodeToString(certificate.getEncoded());
        //binarySecurityToken.setTextContent(certBase64);
        byte[] publicKeyBytes = certificate.getPublicKey().getEncoded();
        String keyBase64 = java.util.Base64.getEncoder().encodeToString(publicKeyBytes);
        binarySecurityToken.setTextContent(keyBase64);
        //security.appendChild(binarySecurityToken);

        
        // 9. Crear firma
        XMLSignature signature = new XMLSignature(
            doc,
            "",
            XMLSignature.ALGO_ID_SIGNATURE_RSA_SHA256,
            org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS
        );

        String signatureId = "Signature-" + java.util.UUID.randomUUID().toString();
        signature.setId(signatureId);
        //security.appendChild(signature.getElement());
        
        // 10. ID para el Body (usar wsu:Id, NO Id simple)
        String bodyId = "Body-" + java.util.UUID.randomUUID().toString();
        soapBody.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            bodyId
        );
        
        soapBody.setAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "wsu:Id",
            bodyId
        );

        // ✅ FORMA 1: Usar setIdAttributeNS (Java nativo)
        soapBody.setIdAttributeNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd",
            "Id",
            true
        );
     // Verificar que se registró correctamente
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
                System.out.println("✅ ID registrado manualmente con IdResolver");
            }
        }

        Element keyInfo = doc.createElementNS("http://www.w3.org/2000/09/xmldsig#", "ds:KeyInfo");
        
        // SecurityTokenReference - SOLO ESTO, sin X509Data
        Element secTokenRef = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:SecurityTokenReference"
        );
        
        Element reference = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Reference"
        );
        reference.setAttribute("URI", "#" + tokenId);
        reference.setAttribute("ValueType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");
        
        secTokenRef.appendChild(reference);
        keyInfo.appendChild(secTokenRef);
        signature.getElement().appendChild(keyInfo);
        
        security.appendChild(binarySecurityToken);  // 1º
        security.appendChild(timestamp);        // 2º
        security.appendChild(usernameToken); // 3º
        security.appendChild(signature.getElement());// 4º
        // 11. Registrar el ID para que Apache XML Security lo encuentre
        //org.apache.xml.security.utils.IdResolver.registerElementById(soapBody, bodyId);
        
        // 12. Agregar referencias a firmar
        // Referencia al Body
        Transforms transformsBody = new Transforms(doc);
        transformsBody.addTransform(Transforms.TRANSFORM_ENVELOPED_SIGNATURE); // ✅ NUEVO
        transformsBody.addTransform(org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS);

        signature.addDocument(
            "#" + bodyId,
            transformsBody,
            "http://www.w3.org/2001/04/xmlenc#sha256"
        );
        // Referencia al Timestamp (MUY IMPORTANTE - requerido por DIAN)
     // 12. REFERENCIA AL TIMESTAMP - SIN ENVELOPED
        Transforms transformsTS = new Transforms(doc);
        transformsTS.addTransform(org.apache.xml.security.c14n.Canonicalizer.ALGO_ID_C14N_EXCL_OMIT_COMMENTS);

        signature.addDocument(
            "#" + timestampId,
            transformsTS,
            "http://www.w3.org/2001/04/xmlenc#sha256"
        );
        
        // 13. KeyInfo con referencia al token
        /*Element keyInfo = doc.createElementNS("http://www.w3.org/2000/09/xmldsig#", "ds:KeyInfo");
        
        Element securityTokenReference = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:SecurityTokenReference"
        );
        
        Element reference = doc.createElementNS(
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
            "wsse:Reference"
        );
        reference.setAttribute("URI", "#" + tokenId);
        reference.setAttribute("ValueType", 
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3");
        
        securityTokenReference.appendChild(reference);*/
        
        //Element keyInfoX509Data = doc.createElementNS("http://www.w3.org/2000/09/xmldsig#", "ds:X509Data");
        Element x509IssuerSerial = doc.createElementNS("http://www.w3.org/2000/09/xmldsig#", "ds:X509IssuerSerial");
        
        // Agregar issuer name y serial number (requerido por DIAN)
        Element x509IssuerName = doc.createElementNS("http://www.w3.org/2000/09/xmldsig#", "ds:X509IssuerName");
        x509IssuerName.setTextContent(certificate.getIssuerX500Principal().getName());
        x509IssuerSerial.appendChild(x509IssuerName);
        
        Element x509SerialNumber = doc.createElementNS("http://www.w3.org/2000/09/xmldsig#", "ds:X509SerialNumber");
        x509SerialNumber.setTextContent(certificate.getSerialNumber().toString());
        x509IssuerSerial.appendChild(x509SerialNumber);
        
        //keyInfoX509Data.appendChild(x509IssuerSerial);
        
        // Agregar el token de referencia y X509Data al KeyInfo
        //keyInfo.appendChild(securityTokenReference);
        //keyInfo.appendChild(keyInfoX509Data);
        
        //signature.getElement().appendChild(keyInfo);
        
        // 14. Firmar
        signature.sign(privateKey);
        
        // 15. Convertir a String
        TransformerFactory tf = TransformerFactory.newInstance();
        Transformer transformer = tf.newTransformer();
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.INDENT, "no");
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION, "no");        
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(doc), new StreamResult(writer));
        boolean firmaValida = signature.checkSignatureValue(certificate);
        //System.out.println("✅ Firma válida localmente: " + firmaValida);

        if (firmaValida) {
            System.out.println("✅ La firma es correcta. El error debe ser otro (timestamp, formato, etc)");
        } else {
            System.out.println("❌ La firma NO es válida. Problema en la generación de la firma");
        }
        String xmlFirmado = writer.toString().replace("&#13;", "");;
        //System.out.println("🔍SOAP XML generado:");
        //System.out.println(xmlFirmado);        
        return xmlFirmado;
    }
    
    public static void validarCertificadoDIAN(X509Certificate certificate) {
        try {
            /*System.out.println("🔐 VALIDACIÓN COMPLETA CERTIFICADO DIAN");
            System.out.println("========================================");
            
            // Datos básicos
            System.out.println("\n📋 DATOS BÁSICOS:");
            System.out.println("   Versión: " + certificate.getVersion());
            System.out.println("   Serie: " + certificate.getSerialNumber());
            System.out.println("   Algoritmo: " + certificate.getSigAlgName());
            System.out.println("   Emisor: " + certificate.getIssuerX500Principal().getName());
            System.out.println("   Sujeto: " + certificate.getSubjectX500Principal().getName());
            System.out.println("   Válido desde: " + certificate.getNotBefore());
            System.out.println("   Válido hasta: " + certificate.getNotAfter());
            */
            // Validar fechas
            try {
                certificate.checkValidity();
                //System.out.println("✅ Fechas de validez correctas");
            } catch (Exception e) {
                System.out.println("❌ Certificado fuera de validez: " + e.getMessage());
            }
            
            // Verificar emisor DIAN
            String issuer = certificate.getIssuerX500Principal().getName();
            if (issuer.contains("DIAN") || issuer.contains("ANDA") || 
                issuer.contains("CERTICAMARA") || issuer.contains("CAMERFIRMA")) {
                //System.out.println("✅ Emisor autorizado por DIAN");
            } else {
                //System.out.println("⚠️ Emisor no reconocido: " + issuer);
            }
            
            // Verificar NIT en el sujeto (debe tener 9-10 dígitos)
            String subject = certificate.getSubjectX500Principal().getName();
            java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("\\b\\d{9,10}\\b");
            java.util.regex.Matcher matcher = pattern.matcher(subject);
            if (matcher.find()) {
                //System.out.println("✅ NIT encontrado: " + matcher.group());
            } else {
                //System.out.println("⚠️ No se encontró NIT en el certificado");
            }
            
            // Verificar extensiones
            //verificarExtensionesDIAN(certificate);
            
            // Validar propósito de firma
            //System.out.println("\n📌 PROPÓSITO:");
            List<String> extendedKeyUsage = certificate.getExtendedKeyUsage();
            if (extendedKeyUsage != null) {
                for (String usage : extendedKeyUsage) {
                    if (usage.contains("1.3.6.1.5.5.7.3.4") || usage.contains("emailProtection")) {
                     //   System.out.println("✅ Certificado apto para firma digital");
                    } else if (usage.contains("1.3.6.1.5.5.7.3.2") || usage.contains("clientAuth")) {
                    //    System.out.println("⚠️ Certificado para autenticación, no para firma");
                    }
                }
            }
            
        } catch (Exception e) {
            System.out.println("❌ Error validando certificado: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    private static void verificarExtensionesDIAN(X509Certificate cert) throws Exception {
        System.out.println("\n🔍 VERIFICACIÓN DE EXTENSIONES DIAN:");
        
        // 2.5.29.15 - KeyUsage
        boolean[] keyUsage = cert.getKeyUsage();
        if (keyUsage != null) {
        	/*
            System.out.println("✅ KeyUsage presente:");
            System.out.println("   - digitalSignature: " + keyUsage[0]);
            System.out.println("   - nonRepudiation: " + keyUsage[1]);
            System.out.println("   - keyEncipherment: " + keyUsage[2]);
            */
            // DIAN requiere digitalSignature y nonRepudiation
            if (keyUsage[0] && keyUsage[1]) {
                System.out.println("✅ KeyUsage cumple requisitos DIAN");
            } else {
                System.out.println("❌ KeyUsage NO cumple: requiere digitalSignature y nonRepudiation");
            }
        } else {
            System.out.println("❌ KeyUsage no presente");
        }
        
        // 2.5.29.37 - ExtendedKeyUsage
        try {
            List<String> extendedKeyUsage = cert.getExtendedKeyUsage();
            if (extendedKeyUsage != null) {
                System.out.println("✅ ExtendedKeyUsage presente:");
                for (String usage : extendedKeyUsage) {
                    System.out.println("   - " + usage);
                    // Buscar KeyPurposeId.id_kp_emailProtection (1.3.6.1.5.5.7.3.4) que es lo que DIAN usa
                    if (usage.contains("1.3.6.1.5.5.7.3.4") || usage.contains("emailProtection")) {
                        System.out.println("   ✅ Tiene propósito de protección de email/firma");
                    }
                }
            } else {
                System.out.println("⚠️ ExtendedKeyUsage no presente (puede no ser crítico)");
            }
        } catch (Exception e) {
            System.out.println("⚠️ No se pudo leer ExtendedKeyUsage");
        }
        
        // 2.5.29.14 - SubjectKeyIdentifier
        byte[] ski = cert.getExtensionValue("2.5.29.14");
        if (ski != null) {
            System.out.println("✅ SubjectKeyIdentifier presente");
        } else {
            System.out.println("⚠️ SubjectKeyIdentifier no presente");
        }
        
        // 2.5.29.35 - AuthorityKeyIdentifier
        byte[] aki = cert.getExtensionValue("2.5.29.35");
        if (aki != null) {
            System.out.println("✅ AuthorityKeyIdentifier presente");
        } else {
            System.out.println("⚠️ AuthorityKeyIdentifier no presente");
        }
        
        // Buscar específicamente OID de factura electrónica colombiana
        // Algunos certificados tienen OID específicos: 1.2.170.1.21 (Posible OID de DIAN)
        byte[] dianExtension = cert.getExtensionValue("1.2.170.1.21");
        if (dianExtension != null) {
            System.out.println("✅ Extensión específica DIAN encontrada");
        }
    }    
    
    public static void verificarRequisitosEspecificosDIAN(X509Certificate cert) {
        System.out.println("\n🔍 VERIFICACIÓN REQUISITOS ESPECÍFICOS DIAN:");
        
        try {
            // Requisito 1: Versión X.509 v3
            if (cert.getVersion() == 3) {
                System.out.println("✅ [1/5] Versión X.509 v3: OK");
            } else {
                System.out.println("❌ [1/5] Versión X.509 v3: NO");
            }
            
            // Requisito 2: Key Usage con digitalSignature y nonRepudiation
            boolean[] keyUsage = cert.getKeyUsage();
            if (keyUsage != null && keyUsage[0] && keyUsage[1]) {
                System.out.println("✅ [2/5] Key Usage (digitalSignature + nonRepudiation): OK");
            } else {
                System.out.println("❌ [2/5] Key Usage: NO");
            }
            
            // Requisito 3: Extended Key Usage para firma
            List<String> extKeyUsage = cert.getExtendedKeyUsage();
            boolean tieneFirma = false;
            if (extKeyUsage != null) {
                for (String usage : extKeyUsage) {
                    if (usage.contains("1.3.6.1.5.5.7.3.4") || usage.contains("emailProtection")) {
                        tieneFirma = true;
                        break;
                    }
                }
            }
            System.out.println(tieneFirma ? "✅ [3/5] Extended Key Usage para firma: OK" : 
                                         "⚠️ [3/5] Extended Key Usage para firma: No especificado");
            
            // Requisito 4: Emisor confiable
            String issuer = cert.getIssuerX500Principal().getName();
            boolean emisorConfiable = issuer.contains("DIAN") || issuer.contains("ANDA") || 
                                      issuer.contains("CERTICAMARA") || issuer.contains("CAMERFIRMA");
            System.out.println(emisorConfiable ? "✅ [4/5] Emisor confiable: OK" : 
                                               "⚠️ [4/5] Emisor confiable: Verificar: " + issuer);
            
            // Requisito 5: Validez temporal
            try {
                cert.checkValidity();
                System.out.println("✅ [5/5] Certificado vigente: OK");
            } catch (Exception e) {
                System.out.println("❌ [5/5] Certificado NO vigente: " + e.getMessage());
            }
            
        } catch (Exception e) {
            System.out.println("❌ Error verificando requisitos: " + e.getMessage());
        }
    }    
}