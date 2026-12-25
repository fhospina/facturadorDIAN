
package com.solintech.facturador.service;

import java.nio.charset.StandardCharsets;

import org.springframework.stereotype.Service;

import com.solintech.facturador.util.ZipUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;

@Service
public class DianHabService {

	private final DianSoapService dianSoapService;

	public DianHabService(DianSoapService dianSoapService) {
		this.dianSoapService = dianSoapService;
	}

	/**
	 * Genera el ZIP con el XML firmado y lo envía al servicio de habilitación de la
	 * DIAN.
	 */

    public String enviarTestSet(String xmlFirmado, String nombreFactura) throws Exception {
        return enviarTestSetDetallado(xmlFirmado, nombreFactura).zipKey();
    }

	public com.solintech.facturador.dto.DianEnvioResultado enviarTestSetDetallado(String xmlFirmado, String nombreFactura) throws Exception {

		// 1. Preparar nombres de archivos
		String nombreXml = nombreFactura.endsWith(".xml") ? nombreFactura : nombreFactura + ".xml";

		String nombreZip = nombreXml.replaceFirst("(?i)\\.xml$", ".zip");

		// 2. Convertir XML firmado a bytes UTF-8
		byte[] xmlBytes = xmlFirmado.getBytes(StandardCharsets.UTF_8);

		// 3. Generar ZIP en memoria
		byte[] zipBytes = ZipUtil.zipXml(xmlBytes, nombreXml);

		// 4. Guardar evidencia temporal en disco
		Path carpeta = Path.of("target", "dian-debug");

		Files.createDirectories(carpeta);

		Path archivoXml = carpeta.resolve(nombreXml);
		Path archivoZip = carpeta.resolve(nombreZip);

		Files.write(archivoXml, xmlBytes);
		Files.write(archivoZip, zipBytes);
		
		/*
		System.out.println("------------------------------------");
		System.out.println("ARCHIVOS DE DIAGNOSTICO DIAN");
		System.out.println("XML: " + archivoXml.toAbsolutePath());
		System.out.println("ZIP: " + archivoZip.toAbsolutePath());
		System.out.println("XML bytes: " + xmlBytes.length);
		System.out.println("ZIP bytes: " + zipBytes.length);
		System.out.println("------------------------------------");
		*/
		// 5. Enviar exactamente el ZIP guardado
		return dianSoapService.enviarTestSetDetallado(zipBytes, nombreZip);
	}
    /** Genera un ZIP con un único XML firmado y usa SendBillSync. */
    public com.solintech.facturador.dto.DianFacturaSyncResultado enviarFacturaSync(
            String xmlFirmado, String nombreFactura) throws Exception {
        if (xmlFirmado == null || xmlFirmado.isBlank()) {
            throw new IllegalArgumentException("El XML firmado está vacío.");
        }
        String nombreXml = nombreFactura.toLowerCase().endsWith(".xml")
                ? nombreFactura : nombreFactura + ".xml";
        String nombreZip = nombreXml.replaceFirst("(?i)\\.xml$", ".zip");
        byte[] zipBytes = ZipUtil.zipXml(xmlFirmado.getBytes(StandardCharsets.UTF_8), nombreXml);

        Path carpeta = Path.of("target", "dian-debug");
        Files.createDirectories(carpeta);
        Files.writeString(carpeta.resolve(nombreXml), xmlFirmado, StandardCharsets.UTF_8);
        Files.write(carpeta.resolve(nombreZip), zipBytes);

        return dianSoapService.enviarFacturaSync(zipBytes, nombreZip);
    }

}
