package com.solintech.facturador.ubl;

import org.springframework.stereotype.Component;

import com.solintech.facturador.entity.Factura;

import java.time.LocalDate;

@Component
public class UblInvoiceBuilder {

	public String buildXml(Factura f) {

	    return """
<Invoice
 xmlns="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2"
 xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
 xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"
 xmlns:ext="urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2">
    <ext:UBLExtensions>
        <ext:UBLExtension>
            <ext:ExtensionContent/>
        </ext:UBLExtension>
    </ext:UBLExtensions>
    <cbc:UBLVersionID>2.1</cbc:UBLVersionID>
    <cbc:CustomizationID>10</cbc:CustomizationID>
    <cbc:ProfileID>DIAN 2.1: Factura Electrónica de Venta</cbc:ProfileID>
    <cbc:ProfileExecutionID>2</cbc:ProfileExecutionID>
    <cbc:ID>SET-PRUEBA-1</cbc:ID>
    <cbc:IssueDate>2026-02-22</cbc:IssueDate>
    <cbc:IssueTime>10:00:00-05:00</cbc:IssueTime>
    <cbc:InvoiceTypeCode>01</cbc:InvoiceTypeCode>
    <cbc:DocumentCurrencyCode>COP</cbc:DocumentCurrencyCode>
    <!-- EMISOR -->
    <cac:AccountingSupplierParty>
        <cac:Party>
            <cac:PartyTaxScheme>
                <cbc:RegistrationName>SOLUCION E INNOVACION TECNOLIGICA SAS</cbc:RegistrationName>
                <cbc:CompanyID schemeID="9">900344301</cbc:CompanyID>
                <cac:TaxScheme>
                    <cbc:ID>01</cbc:ID>
                    <cbc:Name>IVA</cbc:Name>
                </cac:TaxScheme>
            </cac:PartyTaxScheme>
        </cac:Party>
    </cac:AccountingSupplierParty>
    <!-- CLIENTE -->
    <cac:AccountingCustomerParty>
        <cac:Party>
            <cac:PartyTaxScheme>
                <cbc:RegistrationName>CONSUMIDOR FINAL</cbc:RegistrationName>
                <cbc:CompanyID schemeID="1">222222222222</cbc:CompanyID>
                <cac:TaxScheme>
                    <cbc:ID>ZZ</cbc:ID>
                    <cbc:Name>No aplica</cbc:Name>
                </cac:TaxScheme>
            </cac:PartyTaxScheme>
        </cac:Party>
    </cac:AccountingCustomerParty>
    <!-- TOTALES -->
    <cac:LegalMonetaryTotal>
        <cbc:LineExtensionAmount currencyID="COP">10000.00</cbc:LineExtensionAmount>
        <cbc:TaxExclusiveAmount currencyID="COP">10000.00</cbc:TaxExclusiveAmount>
        <cbc:TaxInclusiveAmount currencyID="COP">11900.00</cbc:TaxInclusiveAmount>
        <cbc:PayableAmount currencyID="COP">11900.00</cbc:PayableAmount>
    </cac:LegalMonetaryTotal>
    <!-- IMPUESTO -->
    <cac:TaxTotal>
        <cbc:TaxAmount currencyID="COP">1900.00</cbc:TaxAmount>
        <cac:TaxSubtotal>
            <cbc:TaxableAmount currencyID="COP">10000.00</cbc:TaxableAmount>
            <cbc:TaxAmount currencyID="COP">1900.00</cbc:TaxAmount>
            <cac:TaxCategory>
                <cbc:Percent>19</cbc:Percent>
                <cac:TaxScheme>
                    <cbc:ID>01</cbc:ID>
                    <cbc:Name>IVA</cbc:Name>
                </cac:TaxScheme>
            </cac:TaxCategory>
        </cac:TaxSubtotal>
    </cac:TaxTotal>
    <!-- ITEM -->
    <cac:InvoiceLine>
        <cbc:ID>1</cbc:ID>
        <cbc:InvoicedQuantity unitCode="EA">1</cbc:InvoicedQuantity>
        <cbc:LineExtensionAmount currencyID="COP">10000.00</cbc:LineExtensionAmount>
        <cac:Item>
            <cbc:Description>PRODUCTO PRUEBA</cbc:Description>
        </cac:Item>
        <cac:Price>
            <cbc:PriceAmount currencyID="COP">10000.00</cbc:PriceAmount>
        </cac:Price>
    </cac:InvoiceLine>
</Invoice>
		""".formatted(
	            f.getPrefijo(),
	            f.getNumero(),
	            f.getFecha(),
	            f.getClienteNumeroDocumento(),
	            f.getClienteNombre(),
	            f.getTotalIva(),
	            f.getTotal(),
	            f.getSubtotal(),
	            f.getSubtotal()
	    );
	}
}
