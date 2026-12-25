
package com.solintech.facturador.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class DianCufeService {

    private final DianHashService hashService;

    @Value("${dian.clave-tecnica}")
    private String claveTecnica;

    @Value("${dian.ambiente}")
    private String ambiente;

    public DianCufeService(DianHashService hashService) {
        this.hashService = hashService;
    }

    public String calcular(
            String numeroFactura,
            String fecha,
            String hora,
            BigDecimal valorBase,
            BigDecimal iva,
            BigDecimal impuestoConsumo,
            BigDecimal ica,
            BigDecimal valorTotal,
            String nitEmisor,
            String nitAdquiriente) {

        validar(
            numeroFactura, fecha, hora,
            valorBase, valorTotal,
            nitEmisor, nitAdquiriente
        );

        String semilla =
                numeroFactura
                + fecha
                + hora
                + formato(valorBase)
                + "01"
                + formato(iva)
                + "04"
                + formato(impuestoConsumo)
                + "03"
                + formato(ica)
                + formato(valorTotal)
                + limpiarIdentificacion(nitEmisor)
                + limpiarIdentificacion(nitAdquiriente)
                + claveTecnica
                + ambiente;

        return hashService.sha384(semilla);
    }

    private String formato(BigDecimal valor) {

        if (valor == null) {
            valor = BigDecimal.ZERO;
        }

        return valor
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString();
    }

    private String limpiarIdentificacion(String identificacion) {
        return identificacion.trim();
    }

    private void validar(
            String numeroFactura,
            String fecha,
            String hora,
            BigDecimal valorBase,
            BigDecimal valorTotal,
            String nitEmisor,
            String nitAdquiriente) {

        if (!StringUtils.hasText(numeroFactura)
                || !StringUtils.hasText(fecha)
                || !StringUtils.hasText(hora)
                || valorBase == null
                || valorTotal == null
                || !StringUtils.hasText(nitEmisor)
                || !StringUtils.hasText(nitAdquiriente)
                || !StringUtils.hasText(claveTecnica)
                || !StringUtils.hasText(ambiente)) {

            throw new IllegalArgumentException(
                "Faltan datos obligatorios para calcular el CUFE"
            );
        }
    }
}
