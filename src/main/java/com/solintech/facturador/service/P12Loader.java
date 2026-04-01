package com.solintech.facturador.service;

import java.io.FileInputStream;
import java.security.KeyStore;

public class P12Loader {

    public static KeyStore.PrivateKeyEntry load() throws Exception {

		String path = "G:/proyectos_spring/facturadorDIAN/src/main/resources/certs/SOLUCION_E_INNOVACION_TECNOLOGICA_SAS.p12";
		String password	= "ercjKcNmIWfBalVo";	

    	KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(new FileInputStream(path), password.toCharArray());

        String alias = ks.aliases().nextElement();

        return (KeyStore.PrivateKeyEntry)
                ks.getEntry(alias, new KeyStore.PasswordProtection(password.toCharArray()));
    }
}
