package com.solintech.facturador.service;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import com.solintech.facturador.util.ZipUtil;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

@Service
@RequiredArgsConstructor
public class DianService {


    public String buildSoap(String zipName, String zipBase64, String testSetId) {
        return """
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"
                           xmlns:wcf="http://wcf.dian.colombia">
               <soap:Header/>
               <soap:Body>
                  <wcf:SendTestSetAsync>
                     <wcf:fileName>%s</wcf:fileName>
                     <wcf:contentFile>%s</wcf:contentFile>
                     <wcf:testSetId>%s</wcf:testSetId>
                  </wcf:SendTestSetAsync>
               </soap:Body>
            </soap:Envelope>
            """.formatted(zipName, zipBase64, testSetId);
    }
    
    

    /*public DianResponse enviar(byte[] xmlFirmado, String nombreFactura) throws Exception {

        byte[] zip = ZipUtil.zipXml(xmlFirmado, nombreFactura);

        //String zipBase64 = Base64.getEncoder().encodeToString(zip);
        ObjectFactory factory = new ObjectFactory();

        SendBillSync req = new SendBillSync();
        req.setFileName(factory.createSendBillSyncFileName(nombreFactura + ".zip"));
        req.setContentFile(factory.createSendBillSyncContentFile(zip));
        //req.setContentFile(factory.createSendBillSyncContentFile(zipBase64));
        //req.setFileName(nombreFactura + ".zip");
        //req.setContentFile(zipBase64);
        DianResponse response =  client.sendBillSync(nombreFactura + ".zip", zip);
        //SendBillSyncResponse response = client.sendBillSync(req);

        validarRespuesta(response);
        
        return response;
    }*/
    
    /*public String enviarTestSet(byte[] xmlFirmado, String nombreFactura, String testSetId) throws Exception {

        byte[] zip = ZipUtil.zipXml(xmlFirmado, nombreFactura);

        UploadDocumentResponse response = client.sendTestSetAsync(nombreFactura + ".zip", zip, testSetId);

        /*if (!"00".equals(response..getStatusCode())) {

            throw new RuntimeException(
                    "ERROR DIAN: " +
                    response.getStatusCode() + " - " +
                    response.getStatusDescription()
            );
        }

        return response.getZipKey().getValue();//.getZipKey(); // 🔥 ESTE ES EL TRACK ID
    }*/
    

}
