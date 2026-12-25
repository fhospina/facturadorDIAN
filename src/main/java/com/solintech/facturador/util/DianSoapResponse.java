package com.solintech.facturador.util;

public record DianSoapResponse(
        int statusCode,
        String body
) {

    public boolean isSuccessful() {
        return statusCode >= 200 && statusCode < 300;
    }
}