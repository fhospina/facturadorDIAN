package com.solintech.facturador.service;

import jakarta.annotation.PostConstruct;

import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.Merlin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Key;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Enumeration;
import java.util.Properties;

@Service
public class DianCertificateService {

    private static final Logger log =
            LoggerFactory.getLogger(DianCertificateService.class);

    @Value("${dian.certificate.path}")
    private String certificatePath;

    @Value("${dian.certificate.password}")
    private String certificatePassword;

    @Value("${dian.certificate.private-password:}")
    private String privateKeyPassword;

    @Value("${dian.certificate.alias:}")
    private String configuredAlias;

    // Objetos del certificado
    private PrivateKey privateKey;

    private X509Certificate certificate;

    private X509Certificate[] certificateChain;

    // Configuración WSS4J
    private Crypto crypto;

    private String alias;

    /**
     * Carga el certificado PKCS12 al iniciar Spring.
     */
    @PostConstruct
    public void init() {

        try {

            log.info("Iniciando carga del certificado DIAN...");

            Path path = Path.of(certificatePath);

            if (!Files.exists(path)) {
                throw new IllegalStateException(
                        "No existe el archivo del certificado: " + path
                );
            }

            // Si no se configura contraseña privada,
            // se utiliza la contraseña del almacén.
            if (privateKeyPassword == null ||
                    privateKeyPassword.isBlank()) {

                privateKeyPassword = certificatePassword;
            }

            // Cargar PKCS12
            KeyStore keyStore = KeyStore.getInstance("PKCS12");

            try (InputStream inputStream = Files.newInputStream(path)) {

                keyStore.load(
                        inputStream,
                        certificatePassword.toCharArray()
                );
            }

            // Seleccionar alias
            this.alias = obtenerAlias(keyStore);

            if (alias == null || alias.isBlank()) {
                throw new IllegalStateException(
                        "No se encontró un alias con llave privada en el PKCS12."
                );
            }

            log.info("Alias del certificado DIAN: {}", alias);

            // Obtener llave privada
            Key key = keyStore.getKey(
                    alias,
                    privateKeyPassword.toCharArray()
            );

            if (!(key instanceof PrivateKey)) {
                throw new IllegalStateException(
                        "No se pudo obtener la llave privada del certificado DIAN."
                );
            }

            this.privateKey = (PrivateKey) key;

            // Obtener certificado principal
            Certificate cert = keyStore.getCertificate(alias);

            if (!(cert instanceof X509Certificate)) {
                throw new IllegalStateException(
                        "El certificado principal no es X.509."
                );
            }

            this.certificate = (X509Certificate) cert;

            // Validar vigencia
            this.certificate.checkValidity();

            // Obtener cadena completa
            Certificate[] chain = keyStore.getCertificateChain(alias);

            if (chain == null || chain.length == 0) {
                throw new IllegalStateException(
                        "El PKCS12 no contiene una cadena de certificados."
                );
            }

            this.certificateChain = new X509Certificate[chain.length];

            for (int i = 0; i < chain.length; i++) {

                if (!(chain[i] instanceof X509Certificate)) {
                    throw new IllegalStateException(
                            "El certificado en posición " + i +
                            " no es X.509."
                    );
                }

                this.certificateChain[i] =
                        (X509Certificate) chain[i];
            }

            if (!certificate.equals(certificateChain[0])) {
                throw new IllegalStateException(
                    "El certificado principal no coincide con el primer certificado de la cadena PKCS12."
                );
            }

            if (!testCertificate()) {
                throw new IllegalStateException(
                    "La llave privada no corresponde al certificado DIAN."
                );
            }            
            // Inicializar Merlin para WSS4J
            inicializarMerlin();

            /*log.info("Certificado DIAN cargado correctamente.");
            log.info("Alias: {}", alias);
            log.info("Cadena de certificados: {} elementos",
                    certificateChain.length);
            log.info("Válido desde: {}", certificate.getNotBefore());
            log.info("Válido hasta: {}", certificate.getNotAfter());*/
            //validarCadenaCertificados();
            //diagnosticarCadenaCertificados();
        } catch (Exception e) {

            log.error(
                    "Error cargando certificado DIAN: {}",
                    e.getMessage(),
                    e
            );

            throw new IllegalStateException(
                    "No fue posible cargar el certificado DIAN.",
                    e
            );
        }
    }

    /**
     * Busca el alias configurado o selecciona
     * automáticamente la primera entrada con llave privada.
     */
    private String obtenerAlias(KeyStore keyStore) throws Exception {

        if (configuredAlias != null &&
                !configuredAlias.isBlank()) {

            if (!keyStore.containsAlias(configuredAlias)) {
                throw new IllegalStateException(
                        "El alias configurado no existe en el PKCS12: "
                                + configuredAlias
                );
            }

            if (!keyStore.isKeyEntry(configuredAlias)) {
                throw new IllegalStateException(
                        "El alias configurado no contiene una llave privada."
                );
            }

            return configuredAlias;
        }

        Enumeration<String> aliases = keyStore.aliases();

        while (aliases.hasMoreElements()) {

            String currentAlias = aliases.nextElement();

            if (keyStore.isKeyEntry(currentAlias)) {
                return currentAlias;
            }
        }

        return null;
    }

    /**
     * Inicializa Merlin de WSS4J con el mismo PKCS12.
     */
    private void inicializarMerlin() throws Exception {

        Properties properties = new Properties();

        properties.setProperty(
                "org.apache.wss4j.crypto.provider",
                Merlin.class.getName()
        );

        properties.setProperty(
                "org.apache.wss4j.crypto.merlin.keystore.type",
                "PKCS12"
        );

        properties.setProperty(
                "org.apache.wss4j.crypto.merlin.keystore.password",
                certificatePassword
        );

        properties.setProperty(
                "org.apache.wss4j.crypto.merlin.keystore.file",
                Path.of(certificatePath).toAbsolutePath().toString()
        );

        properties.setProperty(
                "org.apache.wss4j.crypto.merlin.keystore.alias",
                alias
        );

        properties.setProperty(
                "org.apache.wss4j.crypto.merlin.keystore.private.password",
                privateKeyPassword
        );

        this.crypto = new Merlin(
                properties,
                Thread.currentThread().getContextClassLoader(),
                null
        );

        this.crypto.setDefaultX509Identifier(alias);

        log.info("Merlin WSS4J inicializado correctamente.");
    }

    // ==========================================
    // GETTERS
    // ==========================================

    public PrivateKey getPrivateKey() {
        return privateKey;
    }

    public X509Certificate getCertificate() {
        return certificate;
    }

    public X509Certificate[] getCertificateChain() {

        return certificateChain != null
                ? certificateChain.clone()
                : null;
    }

    /**
     * Verifica que el certificado DIAN esté cargado
     * y que la llave privada esté disponible.
     */
    public boolean testCertificate() {

        try {

            if (certificate == null || privateKey == null) {
                log.error("Certificado o llave privada no disponibles.");
                return false;
            }

            certificate.checkValidity();

            // Verificar que la llave privada pueda firmar
            // y que corresponda al certificado público.
            byte[] challenge = "DIAN-CERTIFICATE-TEST"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);

            java.security.Signature signature =
                    java.security.Signature.getInstance("SHA256withRSA");

            signature.initSign(privateKey);
            signature.update(challenge);

            byte[] signed = signature.sign();

            signature.initVerify(certificate.getPublicKey());
            signature.update(challenge);

            boolean valid = signature.verify(signed);

            log.info("Prueba de certificado DIAN: {}", valid);

            return valid;

        } catch (Exception e) {

            log.error("Error verificando certificado DIAN: {}",
                    e.getMessage(), e);

            return false;
        }
    }    
    public Crypto getCrypto() {
        return crypto;
    }

    public String getAlias() {
        return alias;
    }

    public String getPrivateKeyPassword() {
        return privateKeyPassword;
    }

    public void validarCadenaCertificados() {

        if (certificateChain == null || certificateChain.length == 0) {
            throw new IllegalStateException("Cadena de certificados vacía.");
        }

        for (int i = 0; i < certificateChain.length; i++) {

            X509Certificate actual = certificateChain[i];

            System.out.println("====================================");
            System.out.println("CERTIFICADO [" + i + "]");
            System.out.println("Subject: " + actual.getSubjectX500Principal());
            System.out.println("Issuer : " + actual.getIssuerX500Principal());
            System.out.println("Serial : " + actual.getSerialNumber());

            try {
                actual.checkValidity();

                if (i < certificateChain.length - 1) {

                    X509Certificate emisor = certificateChain[i + 1];

                    actual.verify(emisor.getPublicKey());

                    System.out.println(
                        "Firma verificada con certificado [" + (i + 1) + "]: OK"
                    );

                } else {

                    System.out.println("Último certificado de la cadena.");
                }

            } catch (Exception e) {

                throw new IllegalStateException(
                    "Error validando certificado [" + i + "]: " + e.getMessage(),
                    e
                );
            }
        }
    }
    
    public void diagnosticarCadenaCertificados() {

        if (certificateChain == null || certificateChain.length == 0) {
            throw new IllegalStateException("Cadena de certificados vacía.");
        }

        /*System.out.println("\n========== DIAGNÓSTICO PKCS12 ==========");

        System.out.println("Cantidad certificados: " + certificateChain.length);*/

        for (int i = 0; i < certificateChain.length; i++) {

            X509Certificate cert = certificateChain[i];

            try {
                byte[] encoded = cert.getEncoded();

                byte[] digest = java.security.MessageDigest
                        .getInstance("SHA-256")
                        .digest(encoded);

                String sha256 = java.util.Base64
                        .getEncoder()
                        .encodeToString(digest);

                /*System.out.println("\nCERTIFICADO [" + i + "]");
                System.out.println("Subject: " +
                        cert.getSubjectX500Principal().getName(
                                javax.security.auth.x500.X500Principal.RFC2253));

                System.out.println("Issuer: " +
                        cert.getIssuerX500Principal().getName(
                                javax.security.auth.x500.X500Principal.RFC2253));

                System.out.println("Serial: " + cert.getSerialNumber());

                System.out.println("CertDigest SHA256: " + sha256);

                System.out.println("Válido desde: " + cert.getNotBefore());
                System.out.println("Válido hasta: " + cert.getNotAfter());*/

            } catch (Exception e) {
                throw new IllegalStateException(
                        "Error diagnosticando certificado " + i, e);
            }
        }

        //System.out.println("\n========== FIN DIAGNÓSTICO ==========");
    }    
}

