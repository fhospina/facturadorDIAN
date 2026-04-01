package com.solintech.facturador.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.solintech.facturador.entity.Factura;

public interface FacturaRepository extends JpaRepository<Factura, Long> {
}
