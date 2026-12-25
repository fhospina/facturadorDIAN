package com.solintech.facturador.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class NotaDebitoResponse {
    private Long id;
    private String prefijo;
    private Long numero;
    private LocalDateTime fecha;
    private Long facturaId;
    private String facturaNumero;
    private String facturaCufe;
    private String codigoMotivo;
    private String motivo;
    private BigDecimal subtotal;
    private BigDecimal totalIva;
    private BigDecimal total;
    private String cude;
    private String estadoDian;
    private LocalDateTime fechaValidacionDian;
    private String identificadorDian;
}
