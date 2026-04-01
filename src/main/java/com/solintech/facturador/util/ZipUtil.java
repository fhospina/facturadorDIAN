package com.solintech.facturador.util;

import java.io.ByteArrayOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ZipUtil {

    public static byte[] zipXml(byte[] xml, String nombre) throws Exception {

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(baos);

        ZipEntry entry = new ZipEntry(nombre);
        zip.putNextEntry(entry);
        zip.write(xml);
        zip.closeEntry();
        zip.close();

        return baos.toByteArray();
    }
}
