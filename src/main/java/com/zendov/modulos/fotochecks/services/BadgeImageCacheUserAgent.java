package com.zendov.modulos.fotochecks.services;

import com.openhtmltopdf.outputdevice.helper.ExternalResourceType;
import com.openhtmltopdf.swing.NaiveUserAgent;
import com.zendov.core.security.SafeAssetUrlValidator;
import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UserAgent con caché en memoria por lote para OpenHTMLtoPDF.
 * Previene la descarga repetitiva de imágenes (logos/fondos) al procesar lotes masivos
 * y valida que las URLs pertenezcan al host seguro de Cloudflare R2 vía SafeAssetUrlValidator.
 */
@Slf4j
public class BadgeImageCacheUserAgent extends NaiveUserAgent {

    private final SafeAssetUrlValidator safeAssetUrlValidator;
    private final Map<String, byte[]> imageMemoryCache = new ConcurrentHashMap<>();

    public BadgeImageCacheUserAgent(SafeAssetUrlValidator safeAssetUrlValidator) {
        this.safeAssetUrlValidator = safeAssetUrlValidator;
    }

    public void precacheImage(String url, byte[] data) {
        if (url != null && !url.isBlank() && data != null && data.length > 0) {
            imageMemoryCache.put(url, data);
        }
    }

    @Override
    protected InputStream openStream(String uriStr) {
        if (uriStr == null || uriStr.isBlank()) {
            return null;
        }

        if (uriStr.startsWith("data:image/")) {
            return super.openStream(uriStr);
        }

        if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(uriStr)) {
            log.warn("Bloqueada descarga de recurso no autorizado en fotochecks: {}", uriStr);
            return null;
        }

        byte[] cached = imageMemoryCache.get(uriStr);
        if (cached != null) {
            return new ByteArrayInputStream(cached);
        }

        try {
            URI uri = URI.create(uriStr);
            try (InputStream in = uri.toURL().openStream()) {
                byte[] bytes = in.readAllBytes();
                imageMemoryCache.put(uriStr, bytes);
                log.info("Recurso gráfico descargado y almacenado en caché de memoria para lote: {} ({} bytes)",
                        uriStr, bytes.length);
                return new ByteArrayInputStream(bytes);
            }
        } catch (Exception e) {
            log.warn("No se pudo descargar el recurso para fotochecks desde '{}': {}", uriStr, e.getMessage());
            return null;
        }
    }

    @Override
    public byte[] getBinaryResource(String uri, ExternalResourceType type) {
        byte[] cached = imageMemoryCache.get(uri);
        if (cached != null) {
            return cached;
        }
        byte[] result = super.getBinaryResource(uri, type);
        if (result != null) {
            imageMemoryCache.put(uri, result);
        }
        return result;
    }
}
