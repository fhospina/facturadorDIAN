package com.solintech.facturador.dto;

public record DianFacturaSyncResultado(
        Boolean isValid,
        String statusCode,
        String statusDescription,
        String statusMessage,
        String errorMessage,
        String xmlDocumentKey,
        String xmlBase64Bytes,
        String respuestaSoap) {
}
