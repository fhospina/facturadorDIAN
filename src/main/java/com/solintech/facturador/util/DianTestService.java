package com.solintech.facturador.util;


import org.springframework.stereotype.Service;

@Service
public class DianTestService {

    private final DianSoapClient dianSoapClient;

    public DianTestService(DianSoapClient dianSoapClient) {
        this.dianSoapClient = dianSoapClient;
    }

    public DianSoapResponse enviarFacturaPrueba(
            byte[] zipBytes,
            String testSetId) throws Exception {

        String zipName = "SETP990000000.zip";

        return dianSoapClient.sendTestSetAsync(
                zipName,
                zipBytes,
                testSetId
        );
    }
}