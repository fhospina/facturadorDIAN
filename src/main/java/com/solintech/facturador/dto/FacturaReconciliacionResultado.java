package com.solintech.facturador.dto;

/**
 * Resultado de reconciliación del último intento de transmisión de una factura.
 */
public record FacturaReconciliacionResultado(
        Long facturaId,
        String estadoDian,
        String accion,
        String mensaje,
        boolean requiereSeguimiento) {
}
