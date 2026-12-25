package com.solintech.facturador.service;

import org.springframework.stereotype.Service;

@Service
public class FirmaService {

    private final DianXadesSigner dianXadesSigner;

    public FirmaService(DianXadesSigner dianXadesSigner) {
        this.dianXadesSigner = dianXadesSigner;
    }

    public String firmar(String xml) throws Exception {

        return dianXadesSigner.firmar(xml);
    }
}
