package com.solintech.facturador.service;

import org.springframework.stereotype.Service;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class DianZipService {

    public Path generarZip(Path xmlFirmado, Path zipDestino)
            throws IOException {

        if (!Files.exists(xmlFirmado)) {
            throw new IOException(
                "No existe el XML firmado: " + xmlFirmado
            );
        }

        Files.createDirectories(zipDestino.getParent());

        try (ZipOutputStream zos = new ZipOutputStream(
                new BufferedOutputStream(
                    Files.newOutputStream(zipDestino)
                ))) {

            // El XML queda directamente en la raíz del ZIP.
            ZipEntry entry = new ZipEntry(
                xmlFirmado.getFileName().toString()
            );

            zos.putNextEntry(entry);
            Files.copy(xmlFirmado, zos);
            zos.closeEntry();
        }

        // Verificar que el ZIP se pueda abrir.
        try (java.util.zip.ZipFile zip =
                new java.util.zip.ZipFile(zipDestino.toFile())) {

            if (zip.size() != 1) {
                throw new IOException(
                    "El ZIP debe contener exactamente un XML."
                );
            }
        }

        return zipDestino;
    }
}
