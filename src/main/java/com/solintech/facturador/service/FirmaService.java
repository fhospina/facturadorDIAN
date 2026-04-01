package com.solintech.facturador.service;

import com.solintech.facturador.config.WebClientConfig;

import xades4j.production.XadesBesSigningProfile;
import xades4j.production.XadesSigner;
import xades4j.providers.impl.DirectKeyingDataProvider;

import org.apache.xml.security.Init;
import org.apache.xml.security.signature.XMLSignature;
import org.apache.xml.security.transforms.Transforms;
import org.apache.xml.security.utils.Constants;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

@Service
public class FirmaService {
	
    public String firmar(String xml) throws Exception {

    	InputStream p12 = new ClassPathResource("certs/SOLUCION_E_INNOVACION_TECNOLOGICA_SAS.p12").getInputStream();

        DianXadesSigner signer = new DianXadesSigner();

        String firmado = signer.firmar(xml, p12, "ercjKcNmIWfBalVo");

        return firmado;
    }	
	    
}
