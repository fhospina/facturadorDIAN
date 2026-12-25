
package com.solintech.facturador.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.dto.DianEnvioResultado;
import com.solintech.facturador.dto.DianFacturaSyncResultado;
import com.solintech.facturador.entity.FacturaDetalle;
import com.solintech.facturador.repository.FacturaRepository;
import com.solintech.facturador.repository.FacturaDetalleRepository;
import com.solintech.facturador.ubl.UblInvoiceBuilder;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import java.time.ZoneId;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import com.solintech.facturador.service.DianService.DianStatusZipResponse;
import com.solintech.facturador.service.DianService.DianDocumentStatus;

@Service
@RequiredArgsConstructor
public class FacturaService {

	private final FacturaRepository repo;
	private final FacturaDetalleRepository detalleRepo;

	private final DianHabService dianService;
	private final FirmaService firmaService;
	private final UblInvoiceBuilder ublBuilder;
	private final DianService dianConsultaService;

	/**
	 * Crear factura.
	 */
	@Transactional
	public Factura crear(Factura factura) {

		factura.setFecha(LocalDateTime.now());
		factura.setEstado(1);

		return repo.save(factura);
	}

	/**
	 * Generar XML UBL de una factura.
	 */
	@Transactional
	public String generarXml(Long id) {

		Factura factura = repo.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("No existe la factura con ID: " + id));

		List<FacturaDetalle> detalles = detalleRepo.findByFacturaId(id);

		if (detalles.isEmpty()) {
			throw new IllegalStateException("La factura no tiene detalles registrados: " + id);
		}

		return ublBuilder.buildXml(factura, detalles);
	}

	/**
	 * Listar facturas.
	 */
	public List<Factura> listar() {
		return repo.findAll();
	}

	/**
	 * Procesar factura: 1. Consultar factura. 2. Consultar detalles. 3. Generar XML
	 * UBL. 4. Firmar XML. 5. Enviar a DIAN.
	 */

	@Transactional
	public void procesarFactura(Factura factura) throws Exception {

		if (factura == null || factura.getId() == null) {
			throw new IllegalArgumentException("La factura debe estar guardada previamente.");
		}

		Long id = factura.getId();

		Factura facturaBD = repo.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("No existe la factura con ID: " + id));

		List<FacturaDetalle> detalles = detalleRepo.findByFacturaId(id);

		if (detalles.isEmpty()) {
			throw new IllegalStateException("La factura no tiene detalles registrados.");
		}

		// 1. Actualizar fecha de emisión para esta prueba
		facturaBD.setFecha(LocalDateTime.now(ZoneId.of("America/Bogota")));

		repo.saveAndFlush(facturaBD);

		// 2. Generar XML UBL y persistir evidencia
		String xml = ublBuilder.buildXml(facturaBD, detalles);
		facturaBD.setXmlGenerado(xml);

		// 3. Firmar XML con XAdES
		String xmlFirmado = firmaService.firmar(xml.trim());
		facturaBD.setXmlFirmado(xmlFirmado);
		facturaBD.setEstadoDian("PENDIENTE_ENVIO");
		facturaBD.setMensajeDian(null);
		repo.saveAndFlush(facturaBD);

		// 4. Construir nombre del archivo
		String nombreArchivo = facturaBD.getPrefijo() + facturaBD.getNumero() + ".xml";

		/*
		 * String nombreZip = nombreArchivo.replace(".xml", ".zip");
		 * 
		 * // 5. Comprimir XML firmado byte[] zipBytes =
		 * ZipUtil.zipXml(xmlFirmado.getBytes(StandardCharsets.UTF_8), nombreArchivo);
		 * 
		 * System.out.println("==================================");
		 * System.out.println("FACTURA: " + nombreArchivo); System.out.println("ZIP: " +
		 * nombreZip); System.out.println("TAMAÑO ZIP: " + zipBytes.length);
		 * System.out.println("==================================");
		 */

		// 6. Enviar factura mediante SendBillSync
		// String respuesta = dianService.enviarFacturaSync(zipBytes, nombreZip);

		// 6. Enviar y conservar respuesta SOAP completa
		DianEnvioResultado resultado;
        try {
            resultado = dianService.enviarTestSetDetallado(xmlFirmado, nombreArchivo);
        } catch (Exception ex) {
            facturaBD.setEstadoDian("RESULTADO_INCIERTO");
            facturaBD.setMensajeDian("No se pudo confirmar la respuesta de SendTestSetAsync. "
                    + "No retransmitir sin reconciliar. " + ex.getMessage());
            facturaBD.setFechaEnvioDian(LocalDateTime.now(ZoneId.of("America/Bogota")));
            repo.saveAndFlush(facturaBD);
            throw ex;
        }

		facturaBD.setZipKey(resultado.zipKey());
		facturaBD.setRespuestaDian(resultado.respuestaSoap());
		facturaBD.setFechaEnvioDian(LocalDateTime.now(ZoneId.of("America/Bogota")));

		// HTTP 200 / ZipKey no significa validación documental.
		facturaBD.setEstadoDian(resultado.zipKey() != null && !resultado.zipKey().isBlank()
                ? "ENVIADA" : "RESULTADO_INCIERTO");
		facturaBD.setMensajeDian(resultado.zipKey() != null && !resultado.zipKey().isBlank()
				? "Paquete recibido por DIAN. Pendiente de GetStatusZip."
				: "La respuesta DIAN no contiene ZipKey.");

		repo.saveAndFlush(facturaBD);
		// Consultar automáticamente el resultado.
		//consultarEstadoDian(factura.getId());

	}

    /** Procesa una factura y la envía individualmente mediante SendBillSync (habilitación). */
    @Transactional
    public DianFacturaSyncResultado procesarFacturaSync(Long id) throws Exception {
        Factura factura = repo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No existe la factura con ID: " + id));
        if ("VALIDADA".equalsIgnoreCase(factura.getEstadoDian())) {
            throw new IllegalStateException("La factura ya fue validada por DIAN.");
        }
        if ("ENVIADA".equalsIgnoreCase(factura.getEstadoDian())
                || "PROCESANDO".equalsIgnoreCase(factura.getEstadoDian())) {
            throw new IllegalStateException("La factura ya tiene un envío pendiente. Consulta DIAN antes de reenviar.");
        }
        if ("RESULTADO_INCIERTO".equalsIgnoreCase(factura.getEstadoDian())
                || "ERROR_ENVIO".equalsIgnoreCase(factura.getEstadoDian())) {
            throw new IllegalStateException("La factura tiene un resultado de transmisión no confirmado. Ejecuta la reconciliación antes de reenviar.");
        }

        List<FacturaDetalle> detalles = detalleRepo.findByFacturaId(id);
        if (detalles.isEmpty()) throw new IllegalStateException("La factura no tiene detalles registrados.");

        factura.setFecha(LocalDateTime.now(ZoneId.of("America/Bogota")));
        String xml = ublBuilder.buildXml(factura, detalles);
        factura.setXmlGenerado(xml);
        String xmlFirmado = firmaService.firmar(xml.trim());
        factura.setXmlFirmado(xmlFirmado);
        factura.setEstadoDian("PENDIENTE_ENVIO");
        factura.setMensajeDian("Preparando envío individual SendBillSync en habilitación.");
        repo.saveAndFlush(factura);

        String nombreXml = factura.getPrefijo() + factura.getNumero() + ".xml";
        try {
            DianFacturaSyncResultado resultado = dianService.enviarFacturaSync(xmlFirmado, nombreXml);
            factura.setRespuestaDian(resultado.respuestaSoap());
            factura.setFechaEnvioDian(LocalDateTime.now(ZoneId.of("America/Bogota")));
            factura.setXmlDocumentKey(resultado.xmlDocumentKey());
            if (resultado.isValid() == null) {
                factura.setEstadoDian("RESULTADO_INCIERTO");
                factura.setMensajeDian("SendBillSync no devolvió un resultado documental definitivo. "
                        + "No retransmitir automáticamente; requiere reconciliación. "
                        + resultado.statusDescription());
            } else if (resultado.isValid()) {
                // SendBillSync respondió con resultado definitivo de validación.
                factura.setFechaValidacionDian(LocalDateTime.now(ZoneId.of("America/Bogota")));
                factura.setEstadoDian("VALIDADA");
                factura.setMensajeDian(resultado.statusMessage() != null
                        ? resultado.statusMessage() : "Factura validada por DIAN.");
                if (resultado.xmlBase64Bytes() != null && !resultado.xmlBase64Bytes().isBlank()) {
                    try {
                        byte[] appResponse = Base64.getMimeDecoder().decode(resultado.xmlBase64Bytes());
                        factura.setApplicationResponse(new String(appResponse, StandardCharsets.UTF_8));
                    } catch (IllegalArgumentException ex) {
                        factura.setMensajeDian("Validada; no se pudo decodificar ApplicationResponse: " + ex.getMessage());
                    }
                }
            } else {
                // También registrar cuándo DIAN emitió un rechazo definitivo.
                factura.setFechaValidacionDian(LocalDateTime.now(ZoneId.of("America/Bogota")));
                factura.setEstadoDian("RECHAZADA");
                factura.setMensajeDian(String.join(" ",
                        resultado.statusDescription() == null ? "" : resultado.statusDescription(),
                        resultado.statusMessage() == null ? "" : resultado.statusMessage(),
                        resultado.errorMessage() == null ? "" : resultado.errorMessage()));
            }
            repo.saveAndFlush(factura);
            return resultado;
        } catch (Exception ex) {
            // Persistir estado incierto y no provocar rollback de la transacción.
            String mensaje = "Resultado de transmisión no confirmado. No reenviar sin verificar en DIAN. "
                    + ex.getMessage();
            factura.setEstadoDian("RESULTADO_INCIERTO");
            factura.setMensajeDian(mensaje);
            repo.saveAndFlush(factura);
            return new DianFacturaSyncResultado(null, "TRANSMISSION_UNKNOWN", mensaje,
                    null, null, null, null, null);
        }
    }

	public void procesarFactura(Long id) throws Exception {
	    Factura factura = repo.findById(id)
	            .orElseThrow(() ->
	                new IllegalArgumentException(
	                    "No existe la factura con ID: " + id
	                )
	            );
	    // Evitar transmitir nuevamente una factura validada
	    if ("VALIDADA".equalsIgnoreCase(factura.getEstadoDian())) {
	        throw new IllegalStateException(
	            "La factura ya fue validada por DIAN."
	        );
	    }
	    // Evitar envíos duplicados mientras se procesa
	    if ("ENVIADA".equalsIgnoreCase(factura.getEstadoDian())
	            || "PROCESANDO".equalsIgnoreCase(factura.getEstadoDian())) {
	        throw new IllegalStateException(
	            "La factura ya fue enviada. Consulta su estado DIAN."
	        );
	    }

	    procesarFactura(factura);
	}	
	
    /**
     * Reconcilia el último intento de transmisión.
     *
     * Si existe ZipKey (SendTestSetAsync), consulta GetStatusZip.
     * SendBillSync no entrega ZipKey: ante pérdida de respuesta se marca
     * revisión operativa requerida y no se retransmite automáticamente.
     */
    @Transactional
    public com.solintech.facturador.dto.FacturaReconciliacionResultado reconciliarEstadoFactura(Long facturaId) {
        Factura factura = repo.findById(facturaId)
                .orElseThrow(() -> new IllegalArgumentException("No existe la factura: " + facturaId));

        String estado = factura.getEstadoDian() == null ? "" : factura.getEstadoDian();

        if ("VALIDADA".equalsIgnoreCase(estado) || "RECHAZADA".equalsIgnoreCase(estado)) {
            return new com.solintech.facturador.dto.FacturaReconciliacionResultado(
                    facturaId, estado, "SIN_ACCION",
                    "La DIAN ya devolvió un resultado definitivo.", false);
        }

        if (factura.getZipKey() != null && !factura.getZipKey().isBlank()) {
            Factura actualizada = consultarEstadoDian(facturaId);
            String estadoActual = actualizada.getEstadoDian();
            boolean definitivo = "VALIDADA".equalsIgnoreCase(estadoActual)
                    || "RECHAZADA".equalsIgnoreCase(estadoActual);
            return new com.solintech.facturador.dto.FacturaReconciliacionResultado(
                    facturaId, estadoActual,
                    definitivo ? "RESULTADO_RECUPERADO" : "ESPERAR_Y_CONSULTAR",
                    actualizada.getMensajeDian(), !definitivo);
        }

        if ("RESULTADO_INCIERTO".equalsIgnoreCase(estado)
                || "ERROR_ENVIO".equalsIgnoreCase(estado)
                || "ENVIADA".equalsIgnoreCase(estado)
                || "PROCESANDO".equalsIgnoreCase(estado)) {
            return new com.solintech.facturador.dto.FacturaReconciliacionResultado(
                    facturaId, estado, "REVISION_MANUAL_REQUERIDA",
                    "El envío fue realizado mediante SendBillSync y no existe ZipKey para GetStatusZip. "
                    + "No es seguro retransmitir automáticamente. Verifica el documento en los mecanismos "
                    + "disponibles de DIAN o recupera la respuesta original antes de decidir.",
                    true);
        }

        return new com.solintech.facturador.dto.FacturaReconciliacionResultado(
                facturaId, estado, "SIN_ENVIO_PENDIENTE",
                "No existe un envío pendiente que requiera reconciliación.", false);
    }

	@Transactional
	public Factura consultarEstadoDian(Long facturaId) {

		Factura factura = repo.findById(facturaId)
				.orElseThrow(() -> new IllegalArgumentException("No existe la factura: " + facturaId));

		if (factura.getZipKey() == null || factura.getZipKey().isBlank()) {
			throw new IllegalStateException("La factura no tiene ZipKey para consultar.");
		}

		// Consultar estado del paquete en DIAN.
		DianStatusZipResponse respuesta = dianConsultaService.getStatusZip(factura.getZipKey()).block();

		if (respuesta == null || !respuesta.hasDocuments()) {
			factura.setEstadoDian("ENVIADA");
			factura.setMensajeDian("DIAN todavía no devuelve un resultado documental.");
			return repo.saveAndFlush(factura);
		}

		// Para este flujo esperamos un documento por factura.
		DianDocumentStatus documento = respuesta.documents().get(0);

		factura.setRespuestaEstadoDian(respuesta.rawSoapResponse());

		factura.setXmlDocumentKey(documento.xmlDocumentKey());

		factura.setFechaValidacionDian(LocalDateTime.now(ZoneId.of("America/Bogota")));

		// Guardar ApplicationResponse cuando DIAN lo devuelve.
		if (documento.hasApplicationResponse()) {
			try {
				byte[] xmlBytes = Base64.getMimeDecoder().decode(documento.xmlBase64Bytes());

				factura.setApplicationResponse(new String(xmlBytes, StandardCharsets.UTF_8));

			} catch (IllegalArgumentException e) {
				factura.setMensajeDian("No fue posible decodificar ApplicationResponse: " + e.getMessage());
			}
		}

		// Determinar estado definitivo.
		if (Boolean.TRUE.equals(documento.isValid())) {

			factura.setEstadoDian("VALIDADA");

			factura.setMensajeDian(
					documento.statusMessage() != null ? documento.statusMessage() : "Factura validada por DIAN.");

		} else if (Boolean.FALSE.equals(documento.isValid())) {

			factura.setEstadoDian("RECHAZADA");

			String errores = documento.errors() == null ? "" : String.join(" | ", documento.errors());

			factura.setMensajeDian(documento.statusDescription() + " " + documento.statusMessage() + " " + errores);

		} else {

			factura.setEstadoDian("ENVIADA");

			factura.setMensajeDian("Consulta recibida sin resultado definitivo. " + documento.statusMessage());
		}
		System.out.println(factura.getEstadoDian());
		System.out.println(factura.getMensajeDian());

		return repo.saveAndFlush(factura);
	}

}
