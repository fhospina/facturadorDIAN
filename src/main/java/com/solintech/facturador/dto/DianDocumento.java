package com.solintech.facturador.dto;

import com.solintech.facturador.entity.Factura;

import lombok.Data;

@Data
public class DianDocumento {
    private Factura factura;
    private byte[] xmlFirmado;
    private String cufe;
    private String estadoDian;
    private String xmlBase64Response;
    private String pdfBase64;
    // getters y setters
}