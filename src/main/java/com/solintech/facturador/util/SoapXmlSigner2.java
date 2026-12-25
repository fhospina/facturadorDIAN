package com.solintech.facturador.util;

import org.apache.xml.security.Init;
import org.apache.xml.security.signature.XMLSignature;
import org.apache.xml.security.transforms.Transforms;
import org.apache.xml.security.utils.IdResolver;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.StringWriter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

import java.text.SimpleDateFormat;

import java.util.Base64;
import java.util.Date;
import java.util.Enumeration;
import java.util.TimeZone;
import java.util.UUID;

public class SoapXmlSigner2 {

	private static final String SOAP = "http://www.w3.org/2003/05/soap-envelope";

	private static final String WSA = "http://www.w3.org/2005/08/addressing";

	private static final String WSSE = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd";

	private static final String WSU = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd";

	private static final String DS = "http://www.w3.org/2000/09/xmldsig#";

	private static final String EC = "http://www.w3.org/2001/10/xml-exc-c14n#";

	private static final String XMLNS = "http://www.w3.org/2000/xmlns/";

	private static final String SHA256 = "http://www.w3.org/2001/04/xmlenc#sha256";

	private static final String ACTION = "http://wcf.dian.colombia/IWcfDianCustomerServices/SendTestSetAsync";

	private static final String DIAN_URL = "https://vpfe-hab.dian.gov.co/WcfDianCustomerServices.svc";

	private static final String X509_VALUE_TYPE = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3";

	private static final String BASE64_ENCODING = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary";

	static {
		Init.init();
	}

	public static String firmarSoapDIAN(String soapXml, String certificadoPath, String password, String nit,
			String softwareId) throws Exception {
		return firmarSoapDIAN(soapXml, certificadoPath, password, nit, softwareId, ACTION, DIAN_URL);
	}

	/** Firma una solicitud SOAP DIAN indicando explícitamente la operación y el endpoint. */
	public static String firmarSoapDIAN(String soapXml, String certificadoPath, String password, String nit,
			String softwareId, String soapAction, String dianUrl) throws Exception {

		if (soapAction == null || soapAction.isBlank() || dianUrl == null || dianUrl.isBlank()) {
			throw new IllegalArgumentException("SOAP Action y endpoint DIAN son obligatorios.");
		}

		/*System.out.println("====================================");
		System.out.println("FIRMANDO SOAP DIAN");
		System.out.println("====================================");*/

		// 1. Cargar certificado PKCS12

		KeyStore keyStore = KeyStore.getInstance("PKCS12");

		try (FileInputStream fis = new FileInputStream(certificadoPath)) {

			keyStore.load(fis, password.toCharArray());
		}

		String alias = null;

		Enumeration<String> aliases = keyStore.aliases();

		while (aliases.hasMoreElements()) {

			String candidate = aliases.nextElement();

			if (keyStore.isKeyEntry(candidate)) {
				alias = candidate;
				break;
			}
		}

		if (alias == null) {
			throw new IllegalStateException("No se encontró clave privada en el PKCS12");
		}

		PrivateKey privateKey = (PrivateKey) keyStore.getKey(alias, password.toCharArray());

		X509Certificate certificate = (X509Certificate) keyStore.getCertificate(alias);

		if (privateKey == null || certificate == null) {
			throw new IllegalStateException("No se pudo cargar el certificado o clave privada");
		}

		certificate.checkValidity();

		/*System.out.println("Certificado cargado correctamente");
		System.out.println("Subject: " + certificate.getSubjectX500Principal().getName());
		System.out.println("Válido hasta: " + certificate.getNotAfter());*/

		// 2. Parsear SOAP

		DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();

		dbf.setNamespaceAware(true);

		dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);

		dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);

		dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);

		dbf.setXIncludeAware(false);
		dbf.setExpandEntityReferences(false);

		Document doc = dbf.newDocumentBuilder()
				.parse(new ByteArrayInputStream(soapXml.getBytes(StandardCharsets.UTF_8)));

		Element envelope = doc.getDocumentElement();

		Element body = (Element) doc.getElementsByTagNameNS(SOAP, "Body").item(0);

		Element header = (Element) doc.getElementsByTagNameNS(SOAP, "Header").item(0);

		if (body == null) {
			throw new IllegalArgumentException("El SOAP no contiene Body");
		}

		if (header == null) {

			header = doc.createElementNS(SOAP, "soap:Header");

			envelope.insertBefore(header, body);
		}

		// 3. Normalizar prefijo SOAP

		envelope.setPrefix("soap");
		header.setPrefix("soap");
		body.setPrefix("soap");

		envelope.setAttributeNS(XMLNS, "xmlns:soap", SOAP);

		envelope.removeAttributeNS(XMLNS, "soap12");

		// 4. Declarar namespaces
		// No declarar xmlns:wsu globalmente en Header.

		header.setAttributeNS(XMLNS, "xmlns:wsa", WSA);

		header.setAttributeNS(XMLNS, "xmlns:wsse", WSSE);

		header.setAttributeNS(XMLNS, "xmlns:ds", DS);

		// 5. Crear WS-Security

		Element security = doc.createElementNS(WSSE, "wsse:Security");

		header.appendChild(security);

		// 6. Timestamp

		String timestampId = "TS-" + UUID.randomUUID();

		Element timestamp = createTimestamp(doc, timestampId);

		security.appendChild(timestamp);

		// 7. BinarySecurityToken

		String binaryTokenId = "X509Token-" + UUID.randomUUID();

		Element binaryToken = createBinarySecurityToken(doc, binaryTokenId, certificate);

		security.appendChild(binaryToken);

		// 8. Action

		Element action = doc.createElementNS(WSA, "wsa:Action");

		action.setTextContent(soapAction);

		header.appendChild(action);

		// 9. To

		String toId = "ID-TO-" + UUID.randomUUID();

		Element to = doc.createElementNS(WSA, "wsa:To");

		to.setTextContent(dianUrl);

		setWsuId(to, toId);

		header.appendChild(to);

		// 10. Crear Signature

		XMLSignature signature = new XMLSignature(doc, "", XMLSignature.ALGO_ID_SIGNATURE_RSA_SHA256, EC);

		signature.setId("Signature-" + UUID.randomUUID());

		security.appendChild(signature.getElement());

		// 11. InclusiveNamespaces en SignedInfo

		Element signedInfo = signature.getSignedInfo().getElement();

		Element canonicalizationMethod = (Element) signedInfo.getElementsByTagNameNS(DS, "CanonicalizationMethod")
				.item(0);

		addInclusiveNamespaces(doc, canonicalizationMethod, "wsa soap wcf");

		// 12. Referencia firmada a wsa:To

		Transforms transforms = new Transforms(doc);

		Element inclusiveNamespaces = doc.createElementNS(EC, "ec:InclusiveNamespaces");

		// Declarar explícitamente el namespace EC
		inclusiveNamespaces.setAttributeNS(XMLNS, "xmlns:ec", EC);

		inclusiveNamespaces.setAttribute("PrefixList", "soap wcf");

		transforms.addTransform(EC, inclusiveNamespaces);

		signature.addDocument("#" + toId, transforms, SHA256);

		// 13. KeyInfo SIN wsu:Id

		Element keyInfo = doc.createElementNS(DS, "ds:KeyInfo");

		// 14. SecurityTokenReference SIN wsu:Id

		Element securityTokenReference = doc.createElementNS(WSSE, "wsse:SecurityTokenReference");

		// 15. Referencia al BinarySecurityToken

		Element reference = doc.createElementNS(WSSE, "wsse:Reference");

		reference.setAttribute("URI", "#" + binaryTokenId);

		reference.setAttribute("ValueType", X509_VALUE_TYPE);

		securityTokenReference.appendChild(reference);

		keyInfo.appendChild(securityTokenReference);

		signature.getElement().appendChild(keyInfo);

		// 16. Firmar

		signature.sign(privateKey);

		// 17. Validar firma antes de serializar

		boolean firmaValida = signature.checkSignatureValue(certificate);

		System.out.println("Firma SOAP antes de serializar: " + firmaValida);

		if (!firmaValida) {
			throw new IllegalStateException("La firma SOAP no pasó validación local");
		}

		String signedInfoAntes = obtenerSignedInfoCanonicalizado(signature);

		/*System.out.println("===== SIGNEDINFO ANTES =====");
		System.out.println(signedInfoAntes);
		System.out.println("============================");*/
		// 18. Validar identificadores WSU

		//validarWsuId(timestamp);
		//validarWsuId(binaryToken);
		//validarWsuId(to);

		// 19. Serializar XML

		TransformerFactory tf = TransformerFactory.newInstance();

		Transformer transformer = tf.newTransformer();

		transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");

		transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");

		transformer.setOutputProperty(OutputKeys.INDENT, "no");

		StringWriter writer = new StringWriter();

		transformer.transform(new DOMSource(doc), new StreamResult(writer));

		String result = writer.toString();

		// Guardar XML antes de validar para poder inspeccionarlo
		//guardarSoapDebug(result);

		// Validar firma después de serializar
		//validarFirmaSerializada(result, certificate);

		/*System.out.println("SOAP firmado correctamente");
		System.out.println("Orden: Security -> Action -> To");
		System.out.println("Referencia firmada: wsa:To");
		System.out.println("Firma: RSA-SHA256");
		System.out.println("Digest: SHA-256");
		System.out.println("Canonicalización: Exclusive C14N");
		System.out.println("SignedInfo PrefixList: wsa soap wcf");
		System.out.println("Reference PrefixList: soap wcf");

		System.out.println("XML diagnóstico: target/soap_dian_debug.xml");

		System.out.println("====================================");*/

		return result;
	}

	// =====================================================
	// INCLUSIVE NAMESPACES
	// =====================================================

	private static void addInclusiveNamespaces(Document doc, Element parent, String prefixList) {

		Element inclusive = doc.createElementNS(EC, "ec:InclusiveNamespaces");

		// Declarar explícitamente el namespace EC
		inclusive.setAttributeNS(XMLNS, "xmlns:ec", EC);

		inclusive.setAttribute("PrefixList", prefixList);

		parent.appendChild(inclusive);
	}

	// =====================================================
	// TIMESTAMP
	// =====================================================

	private static Element createTimestamp(Document doc, String timestampId) {

		Element timestamp = doc.createElementNS(WSU, "wsu:Timestamp");

		setWsuId(timestamp, timestampId);

		SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");

		format.setTimeZone(TimeZone.getTimeZone("UTC"));

		Date now = new Date();

		Date expires = new Date(now.getTime() + 5 * 60 * 1000);

		Element created = doc.createElementNS(WSU, "wsu:Created");

		created.setTextContent(format.format(now));

		Element expiresElement = doc.createElementNS(WSU, "wsu:Expires");

		expiresElement.setTextContent(format.format(expires));

		timestamp.appendChild(created);
		timestamp.appendChild(expiresElement);

		return timestamp;
	}

	// =====================================================
	// BINARY SECURITY TOKEN
	// =====================================================

	private static Element createBinarySecurityToken(Document doc, String id, X509Certificate certificate)
			throws Exception {

		Element token = doc.createElementNS(WSSE, "wsse:BinarySecurityToken");

		token.setAttribute("EncodingType", BASE64_ENCODING);

		token.setAttribute("ValueType", X509_VALUE_TYPE);

		setWsuId(token, id);

		String certBase64 = Base64.getEncoder().encodeToString(certificate.getEncoded());

		token.setTextContent(certBase64);

		return token;
	}

	// =====================================================
	// ASIGNAR WSU:ID
	// =====================================================

	private static void setWsuId(Element element, String id) {

		element.setAttributeNS(XMLNS, "xmlns:wsu", WSU);

		element.setAttributeNS(WSU, "wsu:Id", id);

		Attr attr = element.getAttributeNodeNS(WSU, "Id");

		if (attr == null) {
			throw new IllegalStateException("No se encontró atributo wsu:Id");
		}

		element.setIdAttributeNS(WSU, "Id", true);

		IdResolver.registerElementById(element, attr);
	}

	// =====================================================
	// VALIDAR WSU:ID
	// =====================================================

	private static void validarWsuId(Element element) {

		Attr id = element.getAttributeNodeNS(WSU, "Id");

		if (id == null) {
			throw new IllegalStateException("Falta wsu:Id en " + element.getNodeName());
		}

		if (!element.hasAttributeNS(XMLNS, "wsu")) {
			throw new IllegalStateException("Falta xmlns:wsu en " + element.getNodeName());
		}

		if (!WSU.equals(element.getAttributeNS(XMLNS, "wsu"))) {

			throw new IllegalStateException("Namespace WSU incorrecto en " + element.getNodeName());
		}

		//System.out.println("WSU OK: " + element.getNodeName() + " -> " + id.getValue());
	}

	// =====================================================
	// VALIDAR FIRMA DESPUÉS DE SERIALIZAR
	// =====================================================

	private static void validarFirmaSerializada(String xml, X509Certificate certificate) throws Exception {

		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();

		factory.setNamespaceAware(true);

		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);

		factory.setFeature("http://xml.org/sax/features/external-general-entities", false);

		factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);

		factory.setXIncludeAware(false);
		factory.setExpandEntityReferences(false);

		Document document = factory.newDocumentBuilder()
				.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

		// Registrar los atributos wsu:Id

		NodeList elements = document.getElementsByTagNameNS("*", "*");

		for (int i = 0; i < elements.getLength(); i++) {

			Element element = (Element) elements.item(i);

			Attr id = element.getAttributeNodeNS(WSU, "Id");

			if (id != null) {

				element.setIdAttributeNS(WSU, "Id", true);

				IdResolver.registerElementById(element, id);
			}
		}

		// Buscar Signature

		Element signatureElement = (Element) document.getElementsByTagNameNS(DS, "Signature").item(0);

		if (signatureElement == null) {
			throw new IllegalStateException("No se encontró ds:Signature");
		}

		XMLSignature signature = new XMLSignature(signatureElement, "");

		String signedInfoDespues = obtenerSignedInfoCanonicalizado(signature);

		/*System.out.println("===== SIGNEDINFO DESPUES =====");
		System.out.println(signedInfoDespues);
		System.out.println("=============================="); */
		// 1. Validar referencias y DigestValue

		boolean referenciasValidas = signature.getSignedInfo().verify();

		//System.out.println("Referencias XMLDSig después de serializar: " + referenciasValidas);

		// 2. Validar firma completa

		boolean firmaValida = signature.checkSignatureValue(certificate);

		//System.out.println("Firma SOAP después de serializar: " + firmaValida);

		if (!referenciasValidas) {
			throw new IllegalStateException(
					"El DigestValue de una referencia XMLDSig " + "no coincide después de serializar");
		}

		if (!firmaValida) {
			throw new IllegalStateException("La firma criptográfica SOAP no es válida " + "después de serializar");
		}
	}

	// =====================================================
	// GUARDAR SOAP DEBUG REDACTADO
	// =====================================================

	private static void guardarSoapDebug(String soapCompleto) throws Exception {

		String soapDebug = soapCompleto;

		// Ocultar certificado

		soapDebug = soapDebug.replaceAll("(?s)(<wsse:BinarySecurityToken\\b[^>]*>).*?(</wsse:BinarySecurityToken>)",
				"$1CERTIFICADO_REDACTADO$2");

		// Ocultar SignatureValue

		soapDebug = soapDebug.replaceAll("(?s)(<ds:SignatureValue\\b[^>]*>).*?(</ds:SignatureValue>)",
				"$1FIRMA_REDACTADA$2");

		// Ocultar ZIP

		soapDebug = soapDebug.replaceAll("(?s)(<[^>]*contentFile[^>]*>).*?(</[^>]*contentFile>)",
				"$1CONTENIDO_ZIP_REDACTADO$2");

		Path ruta = Paths.get("target", "soap_dian_debug.xml");

		Files.createDirectories(ruta.getParent());

		Files.writeString(ruta, soapDebug, StandardCharsets.UTF_8);

		System.out.println("XML DEBUG generado: " + ruta.toAbsolutePath());
	}

	private static String obtenerSignedInfoCanonicalizado(XMLSignature signature) throws Exception {

		byte[] canonicalized = signature.getSignedInfo().getCanonicalizedOctetStream();

		return new String(canonicalized, StandardCharsets.UTF_8);
	}

}
