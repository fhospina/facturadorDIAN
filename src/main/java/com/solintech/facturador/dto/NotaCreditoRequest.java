package com.solintech.facturador.dto;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
public class NotaCreditoRequest {

    @NotNull
    private Long facturaId;

    @NotBlank
    private String prefijo;

    @NotNull
    @Positive
    private Long numero;

    @NotBlank
    private String codigoMotivo;

    private String motivo;

    @NotNull
    @Valid
    private List<Linea> detalles;

    @Data
    public static class Linea {
        @NotNull
        private Long facturaDetalleId;

        @NotNull
        @Positive
        private BigDecimal cantidad;

        // Opcional: si no se envía, se conserva el precio unitario de la factura.
        @PositiveOrZero
        private BigDecimal precioUnitario;
    }
}
