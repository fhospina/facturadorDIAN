package com.solintech.facturador.service;

import javax.security.auth.x500.X500Principal;

import xades4j.providers.X500NameStyleProvider;

public class DianX500NameStyleProvider implements X500NameStyleProvider {

    @Override
    public X500Principal fromString(String dn) {
        return new X500Principal(dn);
    }

    @Override
    public String toString(X500Principal principal) {

        if (principal == null) {
            throw new IllegalArgumentException(
                    "El X500Principal no puede ser null.");
        }

        return principal.getName(X500Principal.RFC2253);
    }
}