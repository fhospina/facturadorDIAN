package com.solintech.facturador.service;

import org.apache.xml.security.Init;
import org.w3c.dom.*;

import xades4j.production.*;
import xades4j.properties.*;
import xades4j.providers.*;
import xades4j.providers.impl.DirectKeyingDataProvider;
import xades4j.algorithms.*;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.*;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

public class DianXadesSigner {

    static {
        Init.init();
    }

    public String firmar(String xml,
                         InputStream p12,
                         String password)  {
    	try {
	        Document doc = parseXml(xml);
	
	        Node extensionContent = doc
	                .getElementsByTagName("ext:ExtensionContent")
	                .item(0);
	
	        KeyStore ks = KeyStore.getInstance("PKCS12");
	        ks.load(p12, password.toCharArray());
	
	        String alias = ks.aliases().nextElement();
	
	        KeyStore.PrivateKeyEntry keyEntry =
	                (KeyStore.PrivateKeyEntry) ks.getEntry(
	                        alias,
	                        new KeyStore.PasswordProtection(password.toCharArray())
	                );
	
	        X509Certificate cert = (X509Certificate) keyEntry.getCertificate();
	
	        KeyingDataProvider kdp =
	                new DirectKeyingDataProvider(cert, keyEntry.getPrivateKey());
	
	        XadesSigningProfile profile =
	                new XadesBesSigningProfile(kdp);
	                        /*.withSignaturePolicy(
	                                new SignaturePolicyInfo(
	                                        "https://facturaelectronica.dian.gov.co/politicadefirma/v2/politicadefirmav2.pdf",
	                                        new byte[]{},
	                                        "SHA-256"
	                                )
	                        );*/
	
	        XadesSigner signer = profile.newSigner();
	
	        DataObjectDesc ref = new DataObjectReference("")
	                .withTransform(new EnvelopedSignatureTransform());
	
	        signer.sign(
	                new SignedDataObjects(ref),
	                (Element) extensionContent
	        );
	
	        return toString(doc);
    	}catch (Exception e) {
    		return null;
			// TODO: handle exception
		}
    }

    private Document parseXml(String xml) throws Exception {

        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        return dbf.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes()));
    }

    private String toString(Document doc) throws Exception {

        Transformer tf = TransformerFactory.newInstance().newTransformer();
        StringWriter writer = new StringWriter();
        tf.transform(new DOMSource(doc), new StreamResult(writer));
        return writer.toString();
    }
}
