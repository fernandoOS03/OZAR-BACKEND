package com.zendov.modulos.fotochecks.services;

import com.openhtmltopdf.extend.FSStream;
import com.openhtmltopdf.extend.FSStreamFactory;
import com.openhtmltopdf.outputdevice.helper.ExternalResourceType;
import com.openhtmltopdf.swing.NaiveUserAgent;
import com.zendov.core.security.SafeAssetUrlValidator;
import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UserAgent con caché en memoria por lote para OpenHTMLtoPDF.
 * Previene la descarga repetitiva de imágenes (logos/fondos) al procesar lotes masivos
 * y valida que las URLs pertenezcan al host seguro de Cloudflare R2 vía SafeAssetUrlValidator.
 */
@Slf4j
public class BadgeImageCacheUserAgent extends NaiveUserAgent {

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    private static final int MAX_RESOURCE_BYTES = 10 * 1024 * 1024;

    private final SafeAssetUrlValidator safeAssetUrlValidator;
    private final Map<String, byte[]> imageMemoryCache = new ConcurrentHashMap<>();

    public BadgeImageCacheUserAgent(SafeAssetUrlValidator safeAssetUrlValidator) {
        this.safeAssetUrlValidator = safeAssetUrlValidator;
    }

    public FSStreamFactory asStreamFactory() {
        return url -> new FSStream() {
            @Override
            public InputStream getStream() {
                return openStream(url);
            }

            @Override
            public Reader getReader() {
                InputStream in = openStream(url);
                return in != null ? new InputStreamReader(in, StandardCharsets.UTF_8) : null;
            }
        };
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

        if (safeAssetUrlValidator == null || !safeAssetUrlValidator.isValid(uriStr)) {
            log.warn("Bloqueada descarga de recurso no autorizado en fotochecks: {}", uriStr);
            return null;
        }

        byte[] cached = imageMemoryCache.get(uriStr);
        if (cached != null) {
            return new ByteArrayInputStream(cached);
        }

        try {
            URI uri = URI.create(uriStr);
            URLConnection conn = uri.toURL().openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_RESOURCE_BYTES) {
                        log.warn("Recurso gráfico excede el tamaño máximo permitido ({} bytes): {}", MAX_RESOURCE_BYTES, uriStr);
                        return null;
                    }
                    out.write(buffer, 0, read);
                }
                byte[] bytes = out.toByteArray();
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
