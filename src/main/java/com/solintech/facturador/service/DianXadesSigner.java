package com.solintech.facturador.service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import javax.security.auth.x500.X500Principal;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.apache.xml.security.Init;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import xades4j.algorithms.EnvelopedSignatureTransform;
import xades4j.production.BasicSignatureOptions;
import xades4j.production.DataObjectReference;
import xades4j.production.SignedDataObjects;
import xades4j.production.SigningCertificateMode;
import xades4j.production.XadesEpesSigningProfile;
import xades4j.production.XadesSigner;
import xades4j.properties.ObjectIdentifier;
import xades4j.properties.SignaturePolicyBase;
import xades4j.properties.SignaturePolicyIdentifierProperty;
import xades4j.properties.SigningTimeProperty;
import xades4j.properties.SignerRoleProperty;
import xades4j.properties.DataObjectDesc;
import xades4j.properties.IdentifierType;
import xades4j.providers.KeyingDataProvider;
import xades4j.providers.SignaturePolicyInfoProvider;
import xades4j.providers.SignaturePropertiesProvider;
import java.util.UUID;
import xades4j.production.ElementIdGeneratorFactory;

@Service
public class DianXadesSigner {

	private static final String EXT_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";

	private static final String DS_NS = "http://www.w3.org/2000/09/xmldsig#";

	private static final String STS_NS = "dian:gov:co:facturaelectronica:Structures-2-1";

	private static final String XADES_NS = "http://uri.etsi.org/01903/v1.3.2#";

	private static final String POLICY_URL = "https://facturaelectronica.dian.gov.co/politicadefirma/v2/politicadefirmav2.pdf";

	private static final String POLICY_DESCRIPTION = "Política de firma para facturas electrónicas de la República de Colombia.";

	private final DianCertificateService certificateService;

	static {
		Init.init();
	}

	public DianXadesSigner(DianCertificateService certificateService) {
		this.certificateService = certificateService;
	}

	public String firmar(String xml) {

		try {

			Document doc = parseXml(xml);

			Element dianContent = null;
			Element signatureContent = null;

			NodeList extensions = doc.getElementsByTagNameNS(EXT_NS, "UBLExtension");

			if (extensions.getLength() < 2) {
				throw new IllegalStateException("Se requieren dos UBLExtension.");
			}

			for (int i = 0; i < extensions.getLength(); i++) {

				Element extension = (Element) extensions.item(i);

				NodeList contents = extension.getElementsByTagNameNS(EXT_NS, "ExtensionContent");

				if (contents.getLength() == 0) {
					continue;
				}

				Element content = (Element) contents.item(0);

				NodeList dianNodes = content.getElementsByTagNameNS(STS_NS, "DianExtensions");

				NodeList signatureNodes = content.getElementsByTagNameNS(DS_NS, "Signature");

				if (signatureNodes.getLength() > 0) {
					throw new IllegalStateException("El XML ya tiene una firma.");
				}

				if (dianNodes.getLength() > 0) {
					dianContent = content;
				} else if (signatureContent == null) {
					signatureContent = content;
				}
			}

			if (dianContent == null || signatureContent == null) {
				throw new IllegalStateException("No se encontraron las extensiones DIAN y de firma.");
			}

			if (signatureContent.hasChildNodes()) {
				throw new IllegalStateException("La extensión destinada a la firma debe estar vacía.");
			}

			X509Certificate certificate = certificateService.getCertificate();

			PrivateKey privateKey = certificateService.getPrivateKey();

			X509Certificate[] chain = certificateService.getCertificateChain();

			if (certificate == null || privateKey == null) {
				throw new IllegalStateException("Certificado o llave privada no disponibles.");
			}

			if (chain == null || chain.length == 0) {
				throw new IllegalStateException("El PKCS12 no contiene cadena de certificados.");
			}

			certificate.checkValidity();

			if (!certificate.equals(chain[0])) {
				throw new IllegalStateException(
						"El certificado principal no coincide con el primer certificado de la cadena.");
			}

			if (!certificateService.testCertificate()) {
				throw new IllegalStateException("La llave privada no corresponde al certificado.");
			}

			List<X509Certificate> certificateChain = Arrays.asList(chain);

			KeyingDataProvider keyingProvider = new KeyingDataProvider() {

				@Override
				public List<X509Certificate> getSigningCertificateChain() {
					return certificateChain;
				}

				@Override
				public PrivateKey getSigningKey(X509Certificate signingCertificate) {
					return privateKey;
				}
			};

			System.out.println("Certificado firmante: " + certificate.getSubjectX500Principal());

			System.out.println("Cantidad de certificados en cadena: " + certificateChain.size());

			for (int i = 0; i < certificateChain.size(); i++) {

				X509Certificate cert = certificateChain.get(i);

				/*
				 * System.out.println("CERTIFICADO CADENA " + i); System.out.println("Clase: " +
				 * cert.getClass().getName());
				 * 
				 * System.out.println("Issuer: " +
				 * cert.getIssuerX500Principal().getName(X500Principal.RFC2253));
				 * 
				 * System.out.println("Subject: " +
				 * cert.getSubjectX500Principal().getName(X500Principal.RFC2253));
				 */
			}

			/*
			 * Política oficial DIAN.
			 */
			SignaturePolicyInfoProvider policyProvider = new SignaturePolicyInfoProvider() {

				@Override
				public SignaturePolicyBase getSignaturePolicy() {

					try {

						InputStream policyStream = new ClassPathResource("dian/politicadefirmav2.pdf").getInputStream();

						ObjectIdentifier identifier = new ObjectIdentifier(POLICY_URL, IdentifierType.URI,
								POLICY_DESCRIPTION);

						return new SignaturePolicyIdentifierProperty(identifier, policyStream)
								.withLocationUrl(POLICY_URL);

					} catch (Exception e) {
						throw new IllegalStateException("No fue posible cargar la política DIAN.", e);
					}
				}
			};

			/*
			 * Opciones XMLDSig.
			 *
			 * Se incluye el certificado firmante en KeyInfo. La cadena completa se conserva
			 * en el proveedor.
			 */
			BasicSignatureOptions options = new BasicSignatureOptions().signKeyInfo(true)
					.includeSigningCertificate(SigningCertificateMode.SIGNING_CERTIFICATE);

			/*
			 * Propiedades XAdES.
			 */
			SignaturePropertiesProvider signatureProperties = collector -> {

				collector.setSigningTime(new SigningTimeProperty());

				collector.setSignerRole(new SignerRoleProperty().withClaimedRole("supplier"));
			};

			/*
			 * Diagnóstico del nombre del emisor.
			 */
			X500Principal issuer = certificate.getIssuerX500Principal();

			/*
			 * System.out.println("========== DIAGNOSTICO ISSUER ==========");
			 * 
			 * System.out.println("Clase certificado: " + certificate.getClass().getName());
			 * 
			 * System.out.println("Issuer getName(): " + issuer.getName());
			 * 
			 * System.out.println("Issuer RFC2253: " +
			 * issuer.getName(X500Principal.RFC2253));
			 * 
			 * System.out.println("Issuer CANONICAL: " +
			 * issuer.getName(X500Principal.CANONICAL));
			 * 
			 * System.out.println("========================================");
			 */

			/*
			 * Perfil XAdES-EPES.
			 */
			/*
			 * XadesSigner signer = new XadesEpesSigningProfile( keyingProvider,
			 * policyProvider) .withBasicSignatureOptions(options)
			 * .withSignaturePropertiesProvider( signatureProperties) .newSigner();
			 */

			/*
			 * XadesSigner signer = new XadesEpesSigningProfile( keyingProvider,
			 * policyProvider) .withBasicSignatureOptions(options)
			 * .withSignaturePropertiesProvider( signatureProperties)
			 * .withX500NameStyleProvider( new DianX500NameStyleProvider()) .newSigner();
			 */
			XadesSigner signer = new XadesEpesSigningProfile(keyingProvider, policyProvider)
					.withBasicSignatureOptions(options).withSignaturePropertiesProvider(signatureProperties)
					.withElementIdGenerator(() -> {

						// UUID común para los tres identificadores principales
						String baseId = UUID.randomUUID().toString();

						return (namespace, name) -> {

							// Signature
							if ("http://www.w3.org/2000/09/xmldsig#".equals(namespace) && "Signature".equals(name)) {

								return "xmldsig-" + baseId;
							}

							// KeyInfo
							if ("http://www.w3.org/2000/09/xmldsig#".equals(namespace) && "KeyInfo".equals(name)) {

								return "xmldsig-" + baseId + "-keyinfo";
							}

							// SignedProperties
							if ("http://uri.etsi.org/01903/v1.3.2#".equals(namespace)
									&& "SignedProperties".equals(name)) {

								return "xmldsig-" + baseId + "-signedprops";
							}

							// Conservar el comportamiento original para otros elementos
							return name.toLowerCase() + "-" + UUID.randomUUID();
						};
					}).newSigner();
			/*
			 * Referencia al documento completo.
			 */
			DataObjectDesc documentReference = new DataObjectReference("")
					.withTransform(new EnvelopedSignatureTransform());

			/*
			 * System.out.println("========== DIAGNOSTICO X500 BCSTYLE ==========");
			 * 
			 * for (int i = 0; i < certificateChain.size(); i++) {
			 * 
			 * X509Certificate cert = certificateChain.get(i);
			 * 
			 * System.out.println("CERTIFICADO: " + i);
			 * 
			 * System.out.println("ISSUER ORIGINAL: " +
			 * cert.getIssuerX500Principal().getName(X500Principal.RFC2253));
			 * 
			 * System.out.println( "ISSUER BCSTYLE: " + new
			 * DianX500NameStyleProvider().toString(cert.getIssuerX500Principal()));
			 * 
			 * }
			 * 
			 * System.out.println("=============================================");
			 */
			signer.sign(new SignedDataObjects(documentReference), signatureContent);

			// System.out.println("\n========== VALIDACION ANTES DE SERIALIZAR ==========");

			validarFirmaEnMemoria(doc, certificate);

			// System.out.println("========== FIN VALIDACION ANTES DE SERIALIZAR
			// ==========\n");

			/*
			 * Validaciones estructurales.
			 */
			NodeList signatures = doc.getElementsByTagNameNS(DS_NS, "Signature");
			Element signature = (Element) signatures.item(0);

			Element keyInfo = (Element) signature.getElementsByTagNameNS(DS_NS, "KeyInfo").item(0);

			Element signedProperties = (Element) signature.getElementsByTagNameNS(XADES_NS, "SignedProperties").item(0);

			/*
			 * System.out.println("===== IDENTIFICADORES XADES =====");
			 * System.out.println("Signature Id: " + signature.getAttribute("Id"));
			 * System.out.println("KeyInfo Id: " + keyInfo.getAttribute("Id"));
			 * System.out.println("SignedProperties Id: " +
			 * signedProperties.getAttribute("Id"));
			 */

			NodeList refs = signature.getElementsByTagNameNS(DS_NS, "Reference");

			/*
			 * for (int i = 0; i < refs.getLength(); i++) { Element ref = (Element)
			 * refs.item(i); System.out.println("Reference URI: " +
			 * ref.getAttribute("URI")); }
			 */

			// System.out.println("=================================");

			if (signatures.getLength() != 1) {
				throw new IllegalStateException("Debe existir exactamente una ds:Signature.");
			}

			if (signature.getParentNode() != signatureContent) {
				throw new IllegalStateException("La firma no quedó en la segunda extensión.");
			}

			NodeList references = signature.getElementsByTagNameNS(DS_NS, "Reference");

			if (references.getLength() != 3) {
				throw new IllegalStateException(
						"La firma debe contener tres referencias. Encontradas: " + references.getLength());
			}

			if (keyInfo == null || !keyInfo.hasAttribute("Id")) {
				throw new IllegalStateException("KeyInfo no tiene identificador.");
			}

			String keyInfoId = keyInfo.getAttribute("Id");

			boolean referenceKeyInfoFound = false;

			for (int i = 0; i < references.getLength(); i++) {

				Element reference = (Element) references.item(i);

				String uri = reference.getAttribute("URI");

				if (("#" + keyInfoId).equals(uri)) {
					referenceKeyInfoFound = true;
				}
			}

			if (!referenceKeyInfoFound) {
				throw new IllegalStateException("No existe referencia a KeyInfo.");
			}

			if (dianContent.getElementsByTagNameNS(DS_NS, "Signature").getLength() != 0) {

				throw new IllegalStateException("La firma quedó dentro de DianExtensions.");
			}

			/*
			 * Serializar XML firmado.
			 */
			String signedXml = toString(doc);

			if (signedXml == null || signedXml.isBlank()) {
				throw new IllegalStateException("El XML firmado está vacío.");
			}

			/*
			 * Validar la firma sobre el XML serializado.
			 */
			validarFirmaDespuesDeSerializar(signedXml, certificate);

			return signedXml;

		} catch (Exception e) {

			throw new IllegalStateException("Error firmando factura XML XAdES-EPES: " + e.getMessage(), e);
		}
	}

	/*
	 * Valida la firma después de serializar el XML.
	 *
	 * Utiliza el certificado extraído del propio XML para verificar SignatureValue.
	 */
	private void validarFirmaDespuesDeSerializar(String signedXml, X509Certificate certificate) throws Exception {

		Document doc = parseXml(signedXml);

		NodeList signatures = doc.getElementsByTagNameNS(DS_NS, "Signature");

		if (signatures.getLength() != 1) {
			throw new IllegalStateException("El XML serializado debe contener exactamente una firma.");
		}

		Element signatureElement = (Element) signatures.item(0);

		/*
		 * Extraer certificado desde ds:X509Data.
		 */
		NodeList certificados = doc.getElementsByTagNameNS(DS_NS, "X509Certificate");

		if (certificados.getLength() == 0) {
			throw new IllegalStateException("El XML firmado no contiene certificados X509.");
		}

		String certificadoBase64 = certificados.item(0).getTextContent().replaceAll("\\s+", "");

		byte[] certificadoBytes = Base64.getDecoder().decode(certificadoBase64);

		CertificateFactory certificateFactory = CertificateFactory.getInstance("X.509");

		X509Certificate certificadoXml = (X509Certificate) certificateFactory
				.generateCertificate(new ByteArrayInputStream(certificadoBytes));

		/*
		 * Comparar certificado XML contra PKCS12.
		 */
		boolean mismoCertificado = Arrays.equals(certificadoXml.getEncoded(), certificate.getEncoded());

		System.out.println("CERTIFICADO XML COINCIDE CON CERTIFICADO PKCS12: " + mismoCertificado);

		if (!mismoCertificado) {
			throw new IllegalStateException("El certificado del XML no coincide con el certificado PKCS12.");
		}

		/*
		 * Registrar atributos Id para resolver referencias URI="#...".
		 */
		signatureElement.setIdAttribute("Id", true);

		NodeList keyInfos = signatureElement.getElementsByTagNameNS(DS_NS, "KeyInfo");

		if (keyInfos.getLength() > 0) {

			Element keyInfo = (Element) keyInfos.item(0);

			if (keyInfo.hasAttribute("Id")) {
				keyInfo.setIdAttribute("Id", true);
			}
		}

		NodeList signedProperties = signatureElement.getElementsByTagNameNS(XADES_NS, "SignedProperties");

		if (signedProperties.getLength() > 0) {

			Element properties = (Element) signedProperties.item(0);

			if (properties.hasAttribute("Id")) {
				properties.setIdAttribute("Id", true);
			}
		}

		/*
		 * Crear contexto XMLDSig con el certificado extraído del XML.
		 */
		DOMValidateContext context = new DOMValidateContext(certificadoXml.getPublicKey(), signatureElement);

		/*
		 * Configuración de validación.
		 */
		context.setProperty("org.jcp.xml.dsig.secureValidation", Boolean.FALSE);

		XMLSignatureFactory signatureFactory = XMLSignatureFactory.getInstance("DOM");

		XMLSignature signature = signatureFactory.unmarshalXMLSignature(context);
		/*
		 * System.out.println( "ALGORITMO CANONICALIZACION: " +
		 * signature.getSignedInfo().getCanonicalizationMethod().getAlgorithm());
		 * 
		 * System.out.println("ALGORITMO FIRMA: " +
		 * signature.getSignedInfo().getSignatureMethod().getAlgorithm());
		 * 
		 * System.out.println("CANTIDAD REFERENCIAS: " +
		 * signature.getSignedInfo().getReferences().size());
		 */
		/*
		 * Validar SignatureValue.
		 */
		boolean signatureValueValid = signature.getSignatureValue().validate(context);

		// System.out.println("POST-SERIALIZACION SignatureValue: " +
		// signatureValueValid);

		/*
		 * Validar referencias individualmente.
		 */
		@SuppressWarnings("unchecked")
		List<Reference> references = signature.getSignedInfo().getReferences();

		boolean referencesValid = true;

		for (Reference reference : references) {

			boolean valid = reference.validate(context);

			// System.out.println("POST-SERIALIZACION Reference URI=" + reference.getURI() +
			// " VALID=" + valid);

			if (!valid) {
				referencesValid = false;
			}
		}

		/*
		 * Validar firma completa.
		 */
		boolean completeValid = signature.validate(context);

		// System.out.println("POST-SERIALIZACION FIRMA COMPLETA: " + completeValid);

		if (!signatureValueValid || !referencesValid || !completeValid) {

			throw new IllegalStateException("La firma XMLDSig no es válida después de serializar.");
		}

		// System.out.println("FIRMA XADES VALIDA DESPUES DE SERIALIZAR");
	}

	/*
	 * Parsear XML con protección contra XXE.
	 */
	private Document parseXml(String xml) throws Exception {

		DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();

		dbf.setNamespaceAware(true);

		dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);

		dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);

		dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);

		dbf.setXIncludeAware(false);
		dbf.setExpandEntityReferences(false);

		return dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
	}

	/*
	 * Serializar DOM a String.
	 */
	private String toString(Document doc) throws Exception {

		TransformerFactory factory = TransformerFactory.newInstance();

		Transformer transformer = factory.newTransformer();

		transformer.setOutputProperty(OutputKeys.METHOD, "xml");

		transformer.setOutputProperty(OutputKeys.VERSION, "1.0");

		transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");

		transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");

		transformer.setOutputProperty(OutputKeys.INDENT, "no");

		StringWriter writer = new StringWriter();

		transformer.transform(new DOMSource(doc), new StreamResult(writer));

		return writer.toString();
	}

	private void validarFirmaEnMemoria(Document doc, X509Certificate certificate) throws Exception {

		NodeList signatures = doc.getElementsByTagNameNS(DS_NS, "Signature");

		if (signatures.getLength() != 1) {
			throw new IllegalStateException("Antes de serializar debe existir exactamente una firma.");
		}

		Element signatureElement = (Element) signatures.item(0);

		if (signatureElement.hasAttribute("Id")) {
			signatureElement.setIdAttribute("Id", true);
		}

		NodeList keyInfos = signatureElement.getElementsByTagNameNS(DS_NS, "KeyInfo");

		if (keyInfos.getLength() > 0) {

			Element keyInfo = (Element) keyInfos.item(0);

			if (keyInfo.hasAttribute("Id")) {
				keyInfo.setIdAttribute("Id", true);
			}
		}

		NodeList signedProperties = signatureElement.getElementsByTagNameNS(XADES_NS, "SignedProperties");

		if (signedProperties.getLength() > 0) {

			Element properties = (Element) signedProperties.item(0);

			if (properties.hasAttribute("Id")) {
				properties.setIdAttribute("Id", true);
			}
		}

		DOMValidateContext context = new DOMValidateContext(certificate.getPublicKey(), signatureElement);

		context.setProperty("org.jcp.xml.dsig.secureValidation", Boolean.FALSE);

		XMLSignatureFactory signatureFactory = XMLSignatureFactory.getInstance("DOM");

		XMLSignature signature = signatureFactory.unmarshalXMLSignature(context);

		/*
		 * System.out.println("ALGORITMO CANONICALIZACION ANTES: " +
		 * signature.getSignedInfo().getCanonicalizationMethod().getAlgorithm());
		 * 
		 * System.out.println("ALGORITMO FIRMA ANTES: " +
		 * signature.getSignedInfo().getSignatureMethod().getAlgorithm());
		 * 
		 * System.out.println("REFERENCIAS ANTES: " +
		 * signature.getSignedInfo().getReferences().size());
		 */

		boolean signatureValueValid = signature.getSignatureValue().validate(context);

		// System.out.println("ANTES-SERIALIZACION SignatureValue: " +
		// signatureValueValid);

		@SuppressWarnings("unchecked")
		List<Reference> references = signature.getSignedInfo().getReferences();

		boolean referencesValid = true;

		for (Reference reference : references) {

			boolean valid = reference.validate(context);

			// System.out.println("ANTES-SERIALIZACION Reference URI=" + reference.getURI()
			// + " VALID=" + valid);

			if (!valid) {
				referencesValid = false;
			}
		}

		boolean completeValid = signature.validate(context);

		// System.out.println("ANTES-SERIALIZACION FIRMA COMPLETA: " + completeValid);

		if (!signatureValueValid || !referencesValid || !completeValid) {

			throw new IllegalStateException("La firma no es válida antes de serializar.");
		}

		// System.out.println("FIRMA XADES VALIDA ANTES DE SERIALIZAR");
	}
}
