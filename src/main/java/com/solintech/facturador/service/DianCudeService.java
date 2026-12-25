package com.solintech.facturador.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Cálculo del CUDE para notas crédito y débito según el Anexo Técnico DIAN 1.9,
 * numeral 11.4.3 y 11.4.4. No reutilizar DianCufeService: la semilla del CUDE
 * utiliza el PIN del software y la estructura definida para documentos derivados.
 */
@Service
public class DianCudeService {

    private static final String CODIGO_IVA = "01";
    private static final String CODIGO_INC = "04";
    private static final String CODIGO_ICA = "03";

    private final DianHashService hashService;

    @Value("${dian.software.pin}")
    private String softwarePin;

    @Value("${dian.ambiente:2}")
    private String ambiente;

    @Value("${dian.nit-emisor:900344301}")
    private String nitEmisor;

    public DianCudeService(DianHashService hashService) {
        this.hashService = hashService;
    }

    public String calcularNotaCredito(
            String numeroNota,
            String fecha,
            String hora,
            BigDecimal valorBase,
            BigDecimal iva,
            BigDecimal inc,
            BigDecimal ica,
            BigDecimal valorTotal,
            String nitAdquiriente) {

        validar(numeroNota, fecha, hora, valorBase, valorTotal, nitAdquiriente);

        String semilla = numeroNota
                + fecha
                + hora
                + formato(valorBase)
                + CODIGO_IVA + formato(iva)
                + CODIGO_INC + formato(inc)
                + CODIGO_ICA + formato(ica)
                + formato(valorTotal)
                + soloDigitos(nitEmisor)
                + soloDigitos(nitAdquiriente)
                + softwarePin.trim()
                + ambiente.trim();

        return hashService.sha384(semilla);
    }

    private String formato(BigDecimal valor) {
        // El anexo técnico define dos decimales truncados, no redondeados.
        return (valor == null ? BigDecimal.ZERO : valor)
                .setScale(2, RoundingMode.DOWN)
                .toPlainString();
    }

    private String soloDigitos(String valor) {
        return valor == null ? "" : valor.replaceAll("[^0-9]", "");
    }

    /** CUDE de Nota Débito: misma composición SHA-384 del Anexo Técnico 1.9,
     * usando el ID, fecha/hora, RequestedMonetaryTotal y tributos de DebitNote.
     */
    public String calcularNotaDebito(
            String numeroNota,
            String fecha,
            String hora,
            BigDecimal valorBase,
            BigDecimal iva,
            BigDecimal inc,
            BigDecimal ica,
            BigDecimal valorTotal,
            String nitAdquiriente) {
        validar(numeroNota, fecha, hora, valorBase, valorTotal, nitAdquiriente);
        String semilla = numeroNota
                + fecha
                + hora
                + formato(valorBase)
                + CODIGO_IVA + formato(iva)
                + CODIGO_INC + formato(inc)
                + CODIGO_ICA + formato(ica)
                + formato(valorTotal)
                + soloDigitos(nitEmisor)
                + soloDigitos(nitAdquiriente)
                + softwarePin.trim()
                + ambiente.trim();
        return hashService.sha384(semilla);
    }

    private void validar(String numeroNota, String fecha, String hora,
            BigDecimal valorBase, BigDecimal valorTotal, String nitAdquiriente) {
        if (!StringUtils.hasText(numeroNota)
                || !StringUtils.hasText(fecha)
                || !StringUtils.hasText(hora)
                || valorBase == null
                || valorTotal == null
                || !StringUtils.hasText(nitAdquiriente)
                || !StringUtils.hasText(softwarePin)
                || !StringUtils.hasText(ambiente)
                || !StringUtils.hasText(nitEmisor)) {
            throw new IllegalArgumentException(
                    "Faltan datos obligatorios para calcular el CUDE de la nota crédito.");
        }
        if (valorBase.signum() < 0 || valorTotal.signum() < 0) {
            throw new IllegalArgumentException("Los valores de la nota no pueden ser negativos.");
        }
        if (!ambiente.trim().equals("1") && !ambiente.trim().equals("2")) {
            throw new IllegalStateException("dian.ambiente debe ser 1 (producción) o 2 (pruebas).");
        }
        if (soloDigitos(nitEmisor).isBlank() || soloDigitos(nitAdquiriente).isBlank()) {
            throw new IllegalArgumentException("El NIT del emisor y el documento del adquiriente deben contener dígitos.");
        }
    }
}
