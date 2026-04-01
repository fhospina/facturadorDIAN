package com.solintech.facturador.service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import com.solintech.facturador.util.ZipUtil;

@Service
public class DianHabService {

	@Value("${dian.habilitacion.url}")
	private String dianUrl;

	@Value("${dian.testSetId}")
	private String testSetId;

	private final WebClient webClient;

	public DianHabService(WebClient.Builder builder) {
		this.webClient = builder.build();
	}

	public String enviarTestSet(String xmlFirmado, String nombreFactura) throws Exception {

		try {
			//System.out.println(nombreFactura);
			System.out.println(xmlFirmado);
			byte[] zipBytes = ZipUtil.zipXml(xmlFirmado.getBytes(StandardCharsets.UTF_8), nombreFactura);

			String zipBase64 = Base64.getEncoder().encodeToString(zipBytes);
			
			DianSoapService dianSoapService = new DianSoapService();
			dianSoapService.enviarTestSet(zipBytes, nombreFactura);

			String soap = buildSoap(nombreFactura.replace(".xml", ".zip"), zipBase64);
			//System.out.println(soap.getClass());
			//System.out.println((int) soap.charAt(0));
			//System.out.println(soap);
			/*return webClient.post()
			        .uri(dianUrl)
			        .header("Content-Type",
			                "application/soap+xml; charset=utf-8; action=\"http://wcf.dian.colombia/IWcfDianCustomerServices/SendTestSetAsync\"")
			        .accept(MediaType.APPLICATION_XML)
			        .bodyValue(soap.trim())
			        .retrieve()
			        .bodyToMono(String.class)
			        .block();*/
			String response = WebClient.create("https://vpfe-hab.dian.gov.co")
		            .post()
		            .uri("/WcfDianCustomerServices.svc")
			        .header("Content-Type",
			                "application/soap+xml; charset=utf-8; action=\"http://wcf.dian.colombia/IWcfDianCustomerServices/SendTestSetAsync\"")
			        .accept(MediaType.APPLICATION_XML)
		            /*.contentType(MediaType.TEXT_XML)  // Usa MediaType.TEXT_XML
		            .header("SOAPAction", "http://wcf.dian.colombia/IWcfDianCustomerServices/SendTestSetAsync")
		            .accept(MediaType.TEXT_XML)*/
		            .bodyValue(soap.trim())
		            .retrieve()
			        .bodyToMono(String.class)
		            /*.exchangeToMono(clientResponse -> {
		                System.out.println("=== HEADERS ENVIADOS (REALES) ===");
		                clientResponse.headers().asHttpHeaders().forEach((name, values) -> 
		                    System.out.println(name + ": " + values)
		                );
		                System.out.println("==================================");
		                
		                return clientResponse.bodyToMono(String.class);
		            })*/
		            //.retrieve()
		            .block();
		        
			return response;
	   } catch (WebClientResponseException e) {
	        // Log detallado del error
	        System.err.println("=== ERROR COMPLETO ===");
	        System.err.println("Status Code: " + e.getStatusCode());
	        System.err.println("Status Text: " + e.getStatusText());
	        System.err.println("Headers enviados: ");
	        System.err.println("  Content-Type: text/xml; charset=utf-8");
	        System.err.println("  SOAPAction: http://wcf.dian.colombia/IWcfDianCustomerServices/SendTestSetAsync");
	        System.err.println("Response Headers: " + e.getHeaders());
	        System.err.println("Response Body: " + e.getResponseBodyAsString());
	        System.err.println("=====================");
	        
	        throw new RuntimeException("Error DIAN: " + e.getMessage(), e);
	    }	
	}
	

	private String buildSoap(String zipName, String zipBase64) {

		return """
				<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
				                  xmlns:wcf="http://wcf.dian.colombia">
				   <soapenv:Header/>
				   <soapenv:Body>
				      <wcf:SendTestSetAsync>
				         <wcf:fileName>%s</wcf:fileName>
				         <wcf:contentFile>%s</wcf:contentFile>
				         <wcf:testSetId>%s</wcf:testSetId>
				      </wcf:SendTestSetAsync>
				   </soapenv:Body>
				</soapenv:Envelope>
				""".formatted(zipName.trim(), zipBase64.trim(), testSetId.trim());
	}

	/*public String sendTestSetAsync(String xmlFirmado) {

		String soap = buildSoap(xmlFirmado);

		return webClient.post()
				.uri(dianUrl)
			//	.header("SOAPAction", "http://wcf.dian.colombia/IWcfDianCustomerServices/SendTestSetAsync")
				.header(HttpHeaders.CONTENT_TYPE, "application/soap+xml; charset=utf-8")
				.bodyValue(soap)
				.retrieve()
				.bodyToMono(String.class)
				.block();
	}*/

	/*private String buildSoap(String xmlFirmado) {

	    return """
	        <soap12:Envelope xmlns:soap12="http://www.w3.org/2003/05/soap-envelope"
	                         xmlns:wcf="http://wcf.dian.colombia">
	           <soap12:Header/>
	           <soap12:Body>
	              <wcf:SendTestSetAsync>
	                 <wcf:fileName>test.xml</wcf:fileName>
	                 <wcf:contentFile>%s</wcf:contentFile>
	                 <wcf:testSetId>%s</wcf:testSetId>
	              </wcf:SendTestSetAsync>
	           </soap12:Body>
	        </soap12:Envelope>
	        """.formatted(
	            Base64.getEncoder().encodeToString(xmlFirmado.getBytes(StandardCharsets.UTF_8))
	        );
	}*/

}
