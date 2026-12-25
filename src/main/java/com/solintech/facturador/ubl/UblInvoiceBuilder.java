package com.solintech.facturador.ubl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.entity.FacturaDetalle;
import com.solintech.facturador.service.DianCufeService;
import com.solintech.facturador.service.DianSoftwareSecurityService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UblInvoiceBuilder {

	private static final String NIT_EMISOR = "900344301";
	private static final String DV_EMISOR = "3";

	private static final String NOMBRE_EMISOR = "SOLUCION E INNOVACION TECNOLOGICA S.A.S.";

	private static final String NOMBRE_COMERCIAL = "SOLINTECH S.A.S.";

	private static final String DIRECCION_EMISOR = "AV 6 N 52 N 24 TO 2 AP 602 UR PATIOS DE LA FLORA";

	private static final String CODIGO_MUNICIPIO_EMISOR = "76001";
	private static final String CODIGO_DEPARTAMENTO_EMISOR = "76";
	private static final String CODIGO_POSTAL_EMISOR = "760050";

	private static final String CIUDAD_EMISOR = "Cali";
	private static final String DEPARTAMENTO_EMISOR = "Valle del Cauca";

	private static final String AUTORIZACION = "18760000001";
	private static final String PREFIJO_AUTORIZADO = "SETP";
	private static final String RANGO_DESDE = "990000000";
	private static final String RANGO_HASTA = "995000000";

	private static final String FECHA_INICIO_AUTORIZACION = "2019-01-19";
	private static final String FECHA_FIN_AUTORIZACION = "2030-01-19";

	private static final String AUTH_PROVIDER_ID = "800197268";
	private static final String AUTH_PROVIDER_DV = "4";

	private static final String AGENCIA_DIAN = "195";

	private static final String NOMBRE_AGENCIA_DIAN = "CO, DIAN (Dirección de Impuestos y Aduanas Nacionales)";

	private static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");

	private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");

	private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm:ss-05:00");

	private final DianCufeService cufeService;
	private final DianSoftwareSecurityService softwareSecurityService;

	@Value("${dian.software.id}")
	private String softwareId;

	@Value("${dian.ambiente:2}")
	private String ambiente;

	@Value("${dian.qr-url-habilitacion}")
	private String qrUrlHabilitacion;

	@Value("${dian.qr-url-produccion}")
	private String qrUrlProduccion;
	
	@Value("${dian.emisor.correo}")
	private String correoEmisor;

	public String buildXml(Factura factura, List<FacturaDetalle> detalles) {

		validarFactura(factura, detalles);

		String numeroFactura = factura.getPrefijo() + factura.getNumero();

		LocalDateTime fechaFactura = factura.getFecha();

		if (fechaFactura == null) {
			throw new IllegalStateException("La factura no tiene fecha de generación.");
		}

		String fecha = fechaFactura.format(FORMATO_FECHA);
		String hora = fechaFactura.format(FORMATO_HORA);

		BigDecimal subtotal = cero(factura.getSubtotal());
		BigDecimal total = cero(factura.getTotal());

		Map<String, ImpuestoAgrupado> impuestos = agruparImpuestos(detalles);

		BigDecimal iva = obtenerTotalImpuesto(impuestos, "01");
		BigDecimal inc = obtenerTotalImpuesto(impuestos, "04");
		BigDecimal ica = obtenerTotalImpuesto(impuestos, "03");

		BigDecimal totalImpuestos = iva.add(inc).add(ica);

		BigDecimal totalCalculado = subtotal.add(totalImpuestos);

		if (total.compareTo(totalCalculado) != 0) {
			throw new IllegalStateException("Inconsistencia en totales. Factura: " + formato(total)
					+ ", subtotal + impuestos: " + formato(totalCalculado));
		}

		validarBases(detalles, impuestos);

		String nitAdquiriente = limpiarDocumento(factura.getClienteNumeroDocumento());

		String softwareSecurityCode = softwareSecurityService.calcular(numeroFactura);

		if (softwareSecurityCode == null || softwareSecurityCode.isBlank() || softwareSecurityCode.equals(NIT_EMISOR)) {
			throw new IllegalStateException("El SoftwareSecurityCode calculado no es válido.");
		}

		String cufe = cufeService.calcular(numeroFactura, fecha, hora, subtotal, iva, inc, ica, total, NIT_EMISOR,
				nitAdquiriente);

		// Guardar en la entidad exactamente el CUFE incluido en cbc:UUID y en el QR.
		factura.setCufe(cufe);

		String qrUrl = obtenerUrlQr() + cufe;

		StringBuilder xml = new StringBuilder();

		xml.append("""
				<?xml version="1.0" encoding="UTF-8"?>
				<Invoice
				    xmlns="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2"
				    xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
				    xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"
				    xmlns:ext="urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2"
				    xmlns:sts="dian:gov:co:facturaelectronica:Structures-2-1"
				    xmlns:ds="http://www.w3.org/2000/09/xmldsig#"
				    xmlns:xades="http://uri.etsi.org/01903/v1.3.2#">
				""");

		agregarExtensiones(xml, softwareSecurityCode, qrUrl);

		xml.append("""
				<cbc:UBLVersionID>UBL 2.1</cbc:UBLVersionID>
				<cbc:CustomizationID>10</cbc:CustomizationID>
				<cbc:ProfileID>DIAN 2.1: Factura Electrónica de Venta</cbc:ProfileID>
				<cbc:ProfileExecutionID>%s</cbc:ProfileExecutionID>
				<cbc:ID>%s</cbc:ID>
				<cbc:UUID schemeID="%s" schemeName="CUFE-SHA384">%s</cbc:UUID>
				<cbc:IssueDate>%s</cbc:IssueDate>
				<cbc:IssueTime>%s</cbc:IssueTime>
				<cbc:InvoiceTypeCode>01</cbc:InvoiceTypeCode>
				<cbc:DocumentCurrencyCode>COP</cbc:DocumentCurrencyCode>
				<cbc:LineCountNumeric>%d</cbc:LineCountNumeric>
				""".formatted(escape(ambiente), escape(numeroFactura), escape(ambiente), escape(cufe), fecha, hora,
				detalles.size()));

		agregarEmisor(xml, correoEmisor);		
		agregarAdquiriente(xml, factura);
		agregarMedioPago(xml);
		agregarImpuestosCabecera(xml, impuestos);

		BigDecimal baseImponible = calcularBaseImponible(detalles);

		agregarTotales(xml, subtotal, baseImponible, totalImpuestos, total);

		int consecutivo = 1;

		for (FacturaDetalle detalle : detalles) {
			agregarLinea(xml, detalle, consecutivo++);
		}

		xml.append("</Invoice>");
		return xml.toString();
	}

	private BigDecimal calcularBaseImponible(List<FacturaDetalle> detalles) {

		return detalles.stream().filter(detalle -> !esProductoExcluido(detalle))
				.map(detalle -> cero(detalle.getSubtotal())).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	private void validarFactura(Factura factura, List<FacturaDetalle> detalles) {

		if (factura == null) {
			throw new IllegalArgumentException("La factura es obligatoria.");
		}

		if (factura.getPrefijo() == null || factura.getNumero() == null) {
			throw new IllegalStateException("La factura no tiene prefijo o número.");
		}

		if (detalles == null || detalles.isEmpty()) {
			throw new IllegalStateException("La factura no tiene detalles.");
		}

		if (factura.getFecha() == null) {
			throw new IllegalStateException("La factura no tiene fecha de generación.");
		}

		if (factura.getClienteTipoDocumento() == null || factura.getClienteNumeroDocumento() == null) {
			throw new IllegalStateException("Falta identificación del adquiriente.");
		}

		if (factura.getClienteTipoPersona() == null) {
			throw new IllegalStateException("Falta tipo de persona del adquiriente.");
		}

		if ("2".equals(factura.getClienteTipoPersona())
				&& (factura.getClienteNombres() == null || factura.getClienteApellidos() == null)) {
			throw new IllegalStateException("Para persona natural se requieren nombres y apellidos.");
		}

		if (factura.getClienteCodigoPostal() == null || factura.getClienteCodigoPostal().isBlank()) {
			throw new IllegalStateException("Falta el código postal del adquiriente.");
		}
	}

	private void agregarExtensiones(StringBuilder xml, String softwareSecurityCode, String qrUrl) {

		xml.append(
				"""
						<ext:UBLExtensions>

						    <ext:UBLExtension>
						        <ext:ExtensionContent>
						            <sts:DianExtensions>

						                <sts:InvoiceControl>
						                    <sts:InvoiceAuthorization>%s</sts:InvoiceAuthorization>

						                    <sts:AuthorizationPeriod>
						                        <cbc:StartDate>%s</cbc:StartDate>
						                        <cbc:EndDate>%s</cbc:EndDate>
						                    </sts:AuthorizationPeriod>

						                    <sts:AuthorizedInvoices>
						                        <sts:Prefix>%s</sts:Prefix>
						                        <sts:From>%s</sts:From>
						                        <sts:To>%s</sts:To>
						                    </sts:AuthorizedInvoices>
						                </sts:InvoiceControl>

						                <sts:InvoiceSource>
						                    <cbc:IdentificationCode
						                        listAgencyID="6"
						                        listAgencyName="United Nations Economic Commission for Europe"
						                        listSchemeURI="urn:oasis:names:specification:ubl:codelist:gc:CountryIdentificationCode-2.1">CO</cbc:IdentificationCode>
						                </sts:InvoiceSource>

						                <sts:SoftwareProvider>
						                    <sts:ProviderID
						                        schemeAgencyID="195"
						                        schemeAgencyName="%s"
						                        schemeID="%s"
						                        schemeName="31">%s</sts:ProviderID>

						                    <sts:SoftwareID
						                        schemeAgencyID="195"
						                        schemeAgencyName="%s"
						                        schemeID="%s"
						                        schemeName="31">%s</sts:SoftwareID>
						                </sts:SoftwareProvider>

						                <sts:SoftwareSecurityCode
						                    schemeAgencyID="195"
						                    schemeAgencyName="%s"
						                    schemeID="%s"
						                    schemeName="31">%s</sts:SoftwareSecurityCode>

						                <sts:AuthorizationProvider>
						                    <sts:AuthorizationProviderID
						                        schemeAgencyID="195"
						                        schemeAgencyName="%s"
						                        schemeID="%s"
						                        schemeName="31">%s</sts:AuthorizationProviderID>
						                </sts:AuthorizationProvider>

						                <sts:QRCode>%s</sts:QRCode>

						            </sts:DianExtensions>
						        </ext:ExtensionContent>
						    </ext:UBLExtension>

						    <ext:UBLExtension>
						        <ext:ExtensionContent/>
						    </ext:UBLExtension>

						</ext:UBLExtensions>
						"""
						.formatted(AUTORIZACION, FECHA_INICIO_AUTORIZACION, FECHA_FIN_AUTORIZACION, PREFIJO_AUTORIZADO,
								RANGO_DESDE, RANGO_HASTA,

								NOMBRE_AGENCIA_DIAN, DV_EMISOR, NIT_EMISOR,

								NOMBRE_AGENCIA_DIAN, DV_EMISOR, escape(softwareId),

								NOMBRE_AGENCIA_DIAN, DV_EMISOR, escape(softwareSecurityCode),

								NOMBRE_AGENCIA_DIAN, AUTH_PROVIDER_DV, AUTH_PROVIDER_ID,

								escape(qrUrl)));
	}

	private void agregarEmisor(StringBuilder xml, String correoEmisor) {

		String codigoPostal = "760050";

		if (correoEmisor == null || correoEmisor.isBlank()) {
			throw new IllegalStateException("El correo electrónico del emisor es obligatorio.");
		}

		xml.append("""
				<cac:AccountingSupplierParty>

				    <cbc:AdditionalAccountID>1</cbc:AdditionalAccountID>

				    <cac:Party>

				        <cac:PartyName>
				            <cbc:Name>%s</cbc:Name>
				        </cac:PartyName>

				        <cac:PhysicalLocation>
				            <cac:Address>
				                <cbc:ID>%s</cbc:ID>
				                <cbc:CityName>%s</cbc:CityName>
				                <cbc:PostalZone>%s</cbc:PostalZone>
				                <cbc:CountrySubentity>%s</cbc:CountrySubentity>
				                <cbc:CountrySubentityCode>%s</cbc:CountrySubentityCode>

				                <cac:AddressLine>
				                    <cbc:Line>%s</cbc:Line>
				                </cac:AddressLine>

				                <cac:Country>
				                    <cbc:IdentificationCode>CO</cbc:IdentificationCode>
				                    <cbc:Name languageID="es">Colombia</cbc:Name>
				                </cac:Country>
				            </cac:Address>
				        </cac:PhysicalLocation>

				        <cac:PartyTaxScheme>

				            <cbc:RegistrationName>%s</cbc:RegistrationName>

				            <cbc:CompanyID
				                schemeAgencyID="195"
				                schemeAgencyName="%s"
				                schemeID="%s"
				                schemeName="31">%s</cbc:CompanyID>

				            <cbc:TaxLevelCode listName="48">R-99-PN</cbc:TaxLevelCode>

				            <cac:RegistrationAddress>
				                <cbc:ID>%s</cbc:ID>
				                <cbc:CityName>%s</cbc:CityName>
				                <cbc:PostalZone>%s</cbc:PostalZone>
				                <cbc:CountrySubentity>%s</cbc:CountrySubentity>
				                <cbc:CountrySubentityCode>%s</cbc:CountrySubentityCode>

				                <cac:AddressLine>
				                    <cbc:Line>%s</cbc:Line>
				                </cac:AddressLine>

				                <cac:Country>
				                    <cbc:IdentificationCode>CO</cbc:IdentificationCode>
				                    <cbc:Name languageID="es">Colombia</cbc:Name>
				                </cac:Country>
				            </cac:RegistrationAddress>

				            <cac:TaxScheme>
				                <cbc:ID>ZZ</cbc:ID>
				                <cbc:Name>No aplica</cbc:Name>
				            </cac:TaxScheme>

				        </cac:PartyTaxScheme>

				        <cac:PartyLegalEntity>

				            <cbc:RegistrationName>%s</cbc:RegistrationName>

				            <cbc:CompanyID
				                schemeAgencyID="195"
				                schemeAgencyName="%s"
				                schemeID="%s"
				                schemeName="31">%s</cbc:CompanyID>

				            <cac:CorporateRegistrationScheme>
				                <cbc:ID>%s</cbc:ID>
				            </cac:CorporateRegistrationScheme>

				        </cac:PartyLegalEntity>

				        <cac:Contact>
				            <cbc:Name>%s</cbc:Name>
				            <cbc:ElectronicMail>%s</cbc:ElectronicMail>
				        </cac:Contact>

				    </cac:Party>

				</cac:AccountingSupplierParty>
				""".formatted(

				NOMBRE_COMERCIAL,

				CODIGO_MUNICIPIO_EMISOR, CIUDAD_EMISOR, codigoPostal, DEPARTAMENTO_EMISOR, CODIGO_DEPARTAMENTO_EMISOR,
				escape(DIRECCION_EMISOR),

				escape(NOMBRE_EMISOR), NOMBRE_AGENCIA_DIAN, DV_EMISOR, NIT_EMISOR,

				CODIGO_MUNICIPIO_EMISOR, CIUDAD_EMISOR, codigoPostal, DEPARTAMENTO_EMISOR, CODIGO_DEPARTAMENTO_EMISOR,
				escape(DIRECCION_EMISOR),

				escape(NOMBRE_EMISOR), NOMBRE_AGENCIA_DIAN, DV_EMISOR, NIT_EMISOR,

				PREFIJO_AUTORIZADO,

				escape(NOMBRE_EMISOR), escape(correoEmisor)));
	}

	private void agregarAdquiriente(StringBuilder xml, Factura factura) {

		String tipoDocumento = valor(factura.getClienteTipoDocumento()).trim().toUpperCase();

		String tipoPersona = valor(factura.getClienteTipoPersona()).trim();

		String documento = limpiarDocumento(factura.getClienteNumeroDocumento());

		String nombres = valor(factura.getClienteNombres());
		String apellidos = valor(factura.getClienteApellidos());
		String nombre = valor(factura.getClienteNombre()).trim();

		if (nombre.isBlank()) {
			nombre = (nombres + " " + apellidos).trim();
		}

		// Detectar consumidor final.
		boolean consumidorFinal = documento.matches("2{12,14}") || nombre.equalsIgnoreCase("CONSUMIDOR FINAL");

		String codigoTipoDocumento;
		String dv = "";

		if (consumidorFinal) {

			documento = "222222222222";
			nombre = "CONSUMIDOR FINAL";
			codigoTipoDocumento = "13";
			tipoPersona = "2";
			nombres = "";
			apellidos = "";

		} else {

			if (documento.isBlank()) {
				throw new IllegalStateException("El documento del adquiriente es obligatorio.");
			}

			switch (tipoDocumento) {

			case "CC", "13" -> codigoTipoDocumento = "13";

			case "NIT", "31" -> {

				codigoTipoDocumento = "31";

				dv = valor(factura.getClienteDigitoVerificacion());

				if (dv.isBlank()) {
					throw new IllegalStateException("El NIT del adquiriente requiere DV.");
				}
			}

			default -> throw new IllegalStateException("Tipo de identificación no implementado: " + tipoDocumento);
			}

			if (nombre.isBlank()) {
				throw new IllegalStateException("El nombre del adquiriente es obligatorio.");
			}

			if ("2".equals(tipoPersona) && (nombres.isBlank() || apellidos.isBlank())) {
				throw new IllegalStateException("Faltan nombres o apellidos del adquiriente.");
			}
		}

		// Datos de dirección.
		String direccion = valor(factura.getClienteDireccion());
		String municipio = valor(factura.getClienteCodigoMunicipio());
		String ciudad = valor(factura.getClienteMunicipio());
		String codigoPostal = valor(factura.getClienteCodigoPostal());
		String departamentoCodigo = valor(factura.getClienteCodigoDepartamento());
		String departamento = valor(factura.getClienteDepartamento());

		String paisCodigo = valor(factura.getClienteCodigoPais());
		String pais = valor(factura.getClientePais());

		if (paisCodigo.isBlank()) {
			paisCodigo = "CO";
		}

		if (pais.isBlank()) {
			pais = "Colombia";
		}

		boolean direccionCompleta = !municipio.isBlank() && !ciudad.isBlank() && !departamentoCodigo.isBlank()
				&& !departamento.isBlank() && !direccion.isBlank() && !codigoPostal.isBlank();

		if (!consumidorFinal && !direccionCompleta) {
			throw new IllegalStateException("La dirección del adquiriente está incompleta.");
		}

		// Dirección opcional para consumidor final.
		String direccionXml = "";

		if (direccionCompleta) {

			direccionXml = """
					<cac:PhysicalLocation>
					    <cac:Address>
					        <cbc:ID>%s</cbc:ID>
					        <cbc:CityName>%s</cbc:CityName>
					        <cbc:PostalZone>%s</cbc:PostalZone>
					        <cbc:CountrySubentity>%s</cbc:CountrySubentity>
					        <cbc:CountrySubentityCode>%s</cbc:CountrySubentityCode>
					        <cac:AddressLine>
					            <cbc:Line>%s</cbc:Line>
					        </cac:AddressLine>
					        <cac:Country>
					            <cbc:IdentificationCode>%s</cbc:IdentificationCode>
					            <cbc:Name languageID="es">%s</cbc:Name>
					        </cac:Country>
					    </cac:Address>
					</cac:PhysicalLocation>
					""".formatted(escape(municipio), escape(ciudad), escape(codigoPostal), escape(departamento),
					escape(departamentoCodigo), escape(direccion), escape(paisCodigo), escape(pais));
		}

		// PartyIdentification debe ir antes de PartyName.
		String identificacionXml = """
				<cac:PartyIdentification>
				    <cbc:ID schemeName="%s">%s</cbc:ID>
				</cac:PartyIdentification>
				""".formatted(codigoTipoDocumento, escape(documento));

		// Correo opcional del adquiriente.
		String correo = valor(factura.getClienteCorreo());

		String contactoXml = "";

		if (!correo.isBlank()) {
			contactoXml = """
					<cac:Contact>
					    <cbc:ElectronicMail>%s</cbc:ElectronicMail>
					</cac:Contact>
					""".formatted(escape(correo));
		}

		String personaXml = "";

		if (!consumidorFinal && "2".equals(tipoPersona)) {
			personaXml = generarPersona(nombres, apellidos);
		}

		String responsabilidadFiscal = valor(factura.getClienteResponsabilidadFiscal());

		if (responsabilidadFiscal.isBlank()) {
			responsabilidadFiscal = "R-99-PN";
		}

		String companyIdAtributos = atributoDv(dv);

		xml.append("""
				<cac:AccountingCustomerParty>
				    <cbc:AdditionalAccountID>%s</cbc:AdditionalAccountID>

				    <cac:Party>

				        %s

				        <cac:PartyName>
				            <cbc:Name>%s</cbc:Name>
				        </cac:PartyName>

				        %s

				        <cac:PartyTaxScheme>
				            <cbc:RegistrationName>%s</cbc:RegistrationName>
				            <cbc:CompanyID
				                schemeAgencyID="195"
				                schemeAgencyName="%s"
				                %s
				                schemeName="%s">%s</cbc:CompanyID>

				            <cbc:TaxLevelCode listName="48">%s</cbc:TaxLevelCode>

				            <cac:TaxScheme>
				                <cbc:ID>ZZ</cbc:ID>
				                <cbc:Name>No aplica</cbc:Name>
				            </cac:TaxScheme>
				        </cac:PartyTaxScheme>

				        <cac:PartyLegalEntity>
				            <cbc:RegistrationName>%s</cbc:RegistrationName>
				            <cbc:CompanyID
				                schemeAgencyID="195"
				                schemeAgencyName="%s"
				                %s
				                schemeName="%s">%s</cbc:CompanyID>
				        </cac:PartyLegalEntity>

				        %s
				        %s

				    </cac:Party>
				</cac:AccountingCustomerParty>
				""".formatted(escape(tipoPersona), identificacionXml, escape(nombre), direccionXml, escape(nombre),
				NOMBRE_AGENCIA_DIAN, companyIdAtributos, codigoTipoDocumento, escape(documento),
				escape(responsabilidadFiscal), escape(nombre), NOMBRE_AGENCIA_DIAN, companyIdAtributos,
				codigoTipoDocumento, escape(documento), contactoXml, personaXml));
	}

	private String generarPersona(String nombres, String apellidos) {

		return """
				<cac:Person>
				    <cbc:FirstName>%s</cbc:FirstName>
				    <cbc:FamilyName>%s</cbc:FamilyName>
				</cac:Person>
				""".formatted(escape(nombres), escape(apellidos));
	}

	private String atributoDv(String dv) {
		if (dv == null || dv.isBlank()) {
			return "";
		}
		return "schemeID=\"" + escape(dv) + "\"";
	}

	private void agregarMedioPago(StringBuilder xml) {

		// Contado y efectivo.
		xml.append("""
				<cac:PaymentMeans>
				    <cbc:ID>1</cbc:ID>
				    <cbc:PaymentMeansCode>10</cbc:PaymentMeansCode>
				</cac:PaymentMeans>
				""");
	}

	private Map<String, ImpuestoAgrupado> agruparImpuestos(List<FacturaDetalle> detalles) {

		Map<String, ImpuestoAgrupado> resultado = new LinkedHashMap<>();

		for (FacturaDetalle detalle : detalles) {

			if (esProductoExcluido(detalle)) {
				continue;
			}

			String codigo = obtenerCodigoImpuesto(detalle);

			BigDecimal base = cero(detalle.getSubtotal());
			BigDecimal valorImpuesto = cero(detalle.getValorImpuesto());
			BigDecimal porcentaje = cero(detalle.getPorcentajeIva());

			if (valorImpuesto.compareTo(BigDecimal.ZERO) < 0) {
				throw new IllegalStateException(
						"Valor de impuesto negativo en producto " + detalle.getCodigoProducto());
			}

			String clave = codigo + "|" + porcentaje.stripTrailingZeros().toPlainString();

			ImpuestoAgrupado grupo = resultado.computeIfAbsent(clave,
					k -> new ImpuestoAgrupado(codigo, BigDecimal.ZERO, BigDecimal.ZERO, porcentaje));

			grupo.base = grupo.base.add(base);
			grupo.valor = grupo.valor.add(valorImpuesto);
		}

		return resultado;
	}

	private boolean esProductoExcluido(FacturaDetalle detalle) {

		if (detalle == null) {
			throw new IllegalArgumentException("El detalle de factura no puede ser null.");
		}

		String categoria = detalle.getCodigoCategoriaTributaria();

		if (categoria == null || categoria.isBlank()) {
			throw new IllegalStateException(
					"El producto " + detalle.getCodigoProducto() + " no tiene categoría tributaria configurada.");
		}

		categoria = categoria.trim().toUpperCase();

		return switch (categoria) {
		case "EXCLUIDO" -> true;
		case "GRAVADO" -> false;

		default -> throw new IllegalStateException("Categoría tributaria no reconocida para el producto "
				+ detalle.getCodigoProducto() + ": " + categoria);
		};
	}

	private void agregarImpuestosCabecera(StringBuilder xml, Map<String, ImpuestoAgrupado> impuestos) {

		Map<String, List<ImpuestoAgrupado>> agrupados = new LinkedHashMap<>();

		for (ImpuestoAgrupado impuesto : impuestos.values()) {
			agrupados.computeIfAbsent(impuesto.codigo, k -> new ArrayList<>()).add(impuesto);
		}

		for (Map.Entry<String, List<ImpuestoAgrupado>> entrada : agrupados.entrySet()) {

			BigDecimal totalTributo = entrada.getValue().stream().map(i -> i.valor).reduce(BigDecimal.ZERO,
					BigDecimal::add);

			xml.append("""
					<cac:TaxTotal>
					    <cbc:TaxAmount currencyID="COP">%s</cbc:TaxAmount>
					""".formatted(formato(totalTributo)));

			for (ImpuestoAgrupado impuesto : entrada.getValue()) {

				xml.append("""
						<cac:TaxSubtotal>
						    <cbc:TaxableAmount currencyID="COP">%s</cbc:TaxableAmount>
						    <cbc:TaxAmount currencyID="COP">%s</cbc:TaxAmount>
						    <cac:TaxCategory>
						        <cbc:Percent>%s</cbc:Percent>
						        <cac:TaxScheme>
						            <cbc:ID>%s</cbc:ID>
						            <cbc:Name>%s</cbc:Name>
						        </cac:TaxScheme>
						    </cac:TaxCategory>
						</cac:TaxSubtotal>
						""".formatted(formato(impuesto.base), formato(impuesto.valor), formato(impuesto.porcentaje),
						impuesto.codigo, nombreImpuesto(impuesto.codigo)));
			}

			xml.append("</cac:TaxTotal>");
		}
	}

	private void agregarTotales(StringBuilder xml, BigDecimal subtotal, BigDecimal baseImponible,
			BigDecimal totalImpuestos, BigDecimal total) {

		xml.append("""
				<cac:LegalMonetaryTotal>
				    <cbc:LineExtensionAmount currencyID="COP">%s</cbc:LineExtensionAmount>
				    <cbc:TaxExclusiveAmount currencyID="COP">%s</cbc:TaxExclusiveAmount>
				    <cbc:TaxInclusiveAmount currencyID="COP">%s</cbc:TaxInclusiveAmount>
				    <cbc:AllowanceTotalAmount currencyID="COP">0.00</cbc:AllowanceTotalAmount>
				    <cbc:ChargeTotalAmount currencyID="COP">0.00</cbc:ChargeTotalAmount>
				    <cbc:PrepaidAmount currencyID="COP">0.00</cbc:PrepaidAmount>
				    <cbc:PayableAmount currencyID="COP">%s</cbc:PayableAmount>
				</cac:LegalMonetaryTotal>
				""".formatted(formato(subtotal), formato(baseImponible), formato(subtotal.add(totalImpuestos)),
				formato(total)));
	}

	private void agregarLinea(StringBuilder xml, FacturaDetalle detalle, int consecutivo) {

		if (detalle == null) {
			throw new IllegalArgumentException("El detalle no puede ser null.");
		}

		BigDecimal cantidad = cero(detalle.getCantidad());
		BigDecimal precio = cero(detalle.getPrecioUnitario());
		BigDecimal subtotal = cero(detalle.getSubtotal());
		BigDecimal porcentaje = cero(detalle.getPorcentajeIva());
		BigDecimal valorImpuesto = cero(detalle.getValorImpuesto());

		String descripcion = valor(detalle.getDescripcion());
		String codigoProducto = valor(detalle.getCodigoProducto());
		String codigoUnidad = valor(detalle.getCodigoUnidadMedida());

		if (descripcion.isBlank() || codigoProducto.isBlank() || codigoUnidad.isBlank()) {
			throw new IllegalStateException("Falta información del producto en línea " + consecutivo);
		}

		if (cantidad.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalStateException("Cantidad inválida en línea " + consecutivo);
		}

		BigDecimal subtotalCalculado = cantidad.multiply(precio).setScale(2, RoundingMode.HALF_UP);

		if (subtotalCalculado.compareTo(subtotal.setScale(2, RoundingMode.HALF_UP)) != 0) {
			throw new IllegalStateException("Subtotal incorrecto en línea " + consecutivo);
		}

		boolean excluido = esProductoExcluido(detalle);

		if (excluido) {

			if (valorImpuesto.compareTo(BigDecimal.ZERO) != 0 || porcentaje.compareTo(BigDecimal.ZERO) != 0) {
				throw new IllegalStateException(
						"El producto excluido debe tener impuesto y tarifa cero: " + codigoProducto);
			}

		} else {

			if (porcentaje.compareTo(BigDecimal.ZERO) <= 0) {
				throw new IllegalStateException("Producto gravado sin tarifa válida: " + codigoProducto);
			}

			BigDecimal impuestoCalculado = subtotal.multiply(porcentaje).divide(new BigDecimal("100"), 2,
					RoundingMode.HALF_UP);

			if (impuestoCalculado.compareTo(valorImpuesto.setScale(2, RoundingMode.HALF_UP)) != 0) {
				throw new IllegalStateException("Impuesto incorrecto para producto " + codigoProducto + ". Calculado: "
						+ formato(impuestoCalculado) + ", informado: " + formato(valorImpuesto));
			}
		}

		xml.append("""
				<cac:InvoiceLine>

				    <cbc:ID>%d</cbc:ID>

				    <cbc:InvoicedQuantity unitCode="%s">%s</cbc:InvoicedQuantity>

				    <cbc:LineExtensionAmount currencyID="COP">%s</cbc:LineExtensionAmount>

				""".formatted(consecutivo, escape(codigoUnidad), formato(cantidad), formato(subtotal)));

		/*
		 * Solo se genera TaxTotal para productos gravados. Para productos excluidos se
		 * omite completamente.
		 */
		if (!excluido) {

			String codigoImpuesto = obtenerCodigoImpuesto(detalle);

			xml.append("""
					<cac:TaxTotal>

					    <cbc:TaxAmount currencyID="COP">%s</cbc:TaxAmount>

					    <cac:TaxSubtotal>

					        <cbc:TaxableAmount currencyID="COP">%s</cbc:TaxableAmount>

					        <cbc:TaxAmount currencyID="COP">%s</cbc:TaxAmount>

					        <cac:TaxCategory>

					            <cbc:Percent>%s</cbc:Percent>

					            <cac:TaxScheme>
					                <cbc:ID>%s</cbc:ID>
					                <cbc:Name>%s</cbc:Name>
					            </cac:TaxScheme>

					        </cac:TaxCategory>

					    </cac:TaxSubtotal>

					</cac:TaxTotal>

					""".formatted(formato(valorImpuesto), formato(subtotal), formato(valorImpuesto),
					formato(porcentaje), escape(codigoImpuesto), nombreImpuesto(codigoImpuesto)));
		}

		xml.append("""
				    <cac:Item>

				        <cbc:Description>%s</cbc:Description>

				        <cac:SellersItemIdentification>
				            <cbc:ID>%s</cbc:ID>
				        </cac:SellersItemIdentification>

				        <cac:StandardItemIdentification>
				            <cbc:ID schemeAgencyID="9"
				                    schemeID="999"
				                    schemeName="Estándar de adopción del contribuyente">%s</cbc:ID>
				        </cac:StandardItemIdentification>

				    </cac:Item>

				    <cac:Price>

				        <cbc:PriceAmount currencyID="COP">%s</cbc:PriceAmount>

				        <cbc:BaseQuantity unitCode="%s">1</cbc:BaseQuantity>

				    </cac:Price>

				</cac:InvoiceLine>
				""".formatted(escape(descripcion), escape(codigoProducto), escape(codigoProducto), formato(precio),
				escape(codigoUnidad)));
	}

	private void validarBases(List<FacturaDetalle> detalles, Map<String, ImpuestoAgrupado> impuestos) {

		BigDecimal baseDetalle = detalles.stream().map(d -> cero(d.getSubtotal())).reduce(BigDecimal.ZERO,
				BigDecimal::add);

		BigDecimal baseImpuestos = impuestos.values().stream().map(i -> i.base).reduce(BigDecimal.ZERO,
				BigDecimal::add);

		/*
		 * Las bases gravadas pueden ser menores que el subtotal cuando existen
		 * productos excluidos o no gravados. Por tanto, no deben compararse
		 * directamente.
		 *
		 * La base general se valida con la suma de las líneas.
		 */
		if (baseDetalle.compareTo(BigDecimal.ZERO) < 0 || baseImpuestos.compareTo(baseDetalle) > 0) {
			throw new IllegalStateException("Las bases tributarias superan la base total de líneas.");
		}
	}

	private BigDecimal obtenerTotalImpuesto(Map<String, ImpuestoAgrupado> impuestos, String codigo) {

		return impuestos.values().stream().filter(i -> i.codigo.equals(codigo)).map(i -> i.valor)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	private String obtenerCodigoImpuesto(FacturaDetalle detalle) {

		String codigo = valor(detalle.getCodigoTributo());

		if (codigo.isBlank()) {
			codigo = valor(detalle.getCodigoImpuesto());
		}

		if (codigo.isBlank()) {
			throw new IllegalStateException("El detalle no tiene código de impuesto.");
		}

		return codigo;
	}

	private String nombreImpuesto(String codigo) {

		return switch (codigo) {
		case "01" -> "IVA";
		case "02" -> "IC";
		case "03" -> "ICA";
		case "04" -> "INC";
		default -> throw new IllegalStateException("Código de tributo no configurado: " + codigo);
		};
	}

	private String obtenerUrlQr() {
		return "1".equals(ambiente) ? qrUrlProduccion : qrUrlHabilitacion;
	}

	private BigDecimal cero(BigDecimal valor) {
		return valor == null ? BigDecimal.ZERO : valor;
	}

	private String formato(BigDecimal valor) {
		return cero(valor).setScale(2, RoundingMode.HALF_UP).toPlainString();
	}

	private String valor(String valor) {
		return valor == null ? "" : valor.trim();
	}

	private String limpiarDocumento(String documento) {
		return documento == null ? "" : documento.replaceAll("[^0-9]", "");
	}

	private String escape(String valor) {
		if (valor == null) {
			return "";
		}

		return valor.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
				.replace("'", "&apos;");
	}

	private static class ImpuestoAgrupado {

		private final String codigo;
		private BigDecimal base;
		private BigDecimal valor;
		private final BigDecimal porcentaje;

		private ImpuestoAgrupado(String codigo, BigDecimal base, BigDecimal valor, BigDecimal porcentaje) {

			this.codigo = codigo;
			this.base = base;
			this.valor = valor;
			this.porcentaje = porcentaje;
		}
	}

}
