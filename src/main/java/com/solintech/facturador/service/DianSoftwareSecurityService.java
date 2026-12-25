
package com.solintech.facturador.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class DianSoftwareSecurityService {

    private final DianHashService hashService;

    @Value("${dian.software.id}")
    private String softwareId;

    @Value("${dian.software.pin}")
    private String softwarePin;

    public DianSoftwareSecurityService(DianHashService hashService) {
        this.hashService = hashService;
    }

    public String calcular(String numeroFactura) {

        validarConfiguracion();

        if (!StringUtils.hasText(numeroFactura)) {
            throw new IllegalArgumentException(
                "El número de factura es obligatorio"
            );
        }

        String idSoftware = softwareId.trim();
        String numero = numeroFactura.trim();
        /*System.out.println("FIRMA SOFTWARE");
        System.out.println(idSoftware + " : " +  softwarePin + " : " + numero);*/
        String semilla = idSoftware + softwarePin + numero;

        String resultado = hashService.sha384(semilla);

        if (resultado == null || !resultado.matches("[a-fA-F0-9]{96}")) {
            throw new IllegalStateException(
                "El SoftwareSecurityCode no tiene formato SHA-384 válido."
            );
        }
        /*
        System.out.println("RESULTADO FIRMA SOFTWARE");
        System.out.println(resultado);
        System.out.println(resultado.toLowerCase());
        */
        return resultado.toLowerCase();
    }
    
    private void validarConfiguracion() {

        if (!StringUtils.hasText(softwareId)
                || !StringUtils.hasText(softwarePin)) {

            throw new IllegalStateException(
                "Falta configurar dian.software.id o dian.software.pin"
            );
        }
    }
}
