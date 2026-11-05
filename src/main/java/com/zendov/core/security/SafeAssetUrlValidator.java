package com.zendov.core.security;

import java.net.InetAddress;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

/**
 * Validador de seguridad para URLs de recursos e imágenes para prevenir SSRF (Server-Side Request Forgery).
 * Verifica que las URLs pertenezcan estrictamente al host público configurado en CLOUDFLARE_PUBLIC_URL
 * y bloquea direcciones IP privadas, de metadata y de red local.
 */
@Slf4j
@Component
public class SafeAssetUrlValidator {

    private final String publicUrlBase;
    private final String allowedHost;
    private final String allowedScheme;

    public SafeAssetUrlValidator(@Value("${cloudflare.r2.public-url:}") String publicUrlBase) {
        this.publicUrlBase = publicUrlBase != null ? publicUrlBase.trim() : "";
        String host = null;
        String scheme = null;
        if (!this.publicUrlBase.isBlank()) {
            try {
                URI uri = URI.create(this.publicUrlBase);
                host = uri.getHost();
                scheme = uri.getScheme();
            } catch (Exception e) {
                log.warn("Error analizando cloudflare.r2.public-url '{}': {}", this.publicUrlBase, e.getMessage());
            }
        }
        this.allowedHost = host != null ? host.toLowerCase() : "";
        this.allowedScheme = scheme != null ? scheme.toLowerCase() : "https";
    }

    /**
     * Valida si una URL es segura para ser consumida o renderizada por el servidor.
     *
     * @param url Cadena con la URL a verificar.
     * @return true si la URL es estrictamente válida y segura; false en caso contrario.
     */
    public boolean isValid(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }

        // Rechazar caracteres de control, saltos de línea y delimitadores HTML/CSS antes de cualquier trim()
        if (url.contains("\n") || url.contains("\r") || url.contains("\t")
                || url.contains("\"") || url.contains("'") || url.contains("<") || url.contains(">")) {
            return false;
        }

        String trimmed = url.trim();

        try {
            URI uri = URI.create(trimmed);

            // 1. Validar esquema: debe ser seguro (https)
            String scheme = uri.getScheme();
            if (scheme == null) {
                return false;
            }
            scheme = scheme.toLowerCase();
            if (!"https".equals(scheme)) {
                // Permitir http únicamente si coincide explícitamente con allowedScheme en entornos locales
                if (!scheme.equals(allowedScheme) || allowedHost.isBlank()) {
                    return false;
                }
            }

            // 2. Rechazar credenciales de usuario embebidas (ej. https://user:pass@host)
            if (uri.getUserInfo() != null && !uri.getUserInfo().isBlank()) {
                return false;
            }

            // 3. Validar host
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return false;
            }
            host = host.toLowerCase();

            // 4. Bloquear IPs privadas, de bucle local, de enlace local y endpoints de metadata cloud
            if (isPrivateOrLocalHost(host)) {
                return false;
            }

            // 5. El host debe coincidir estrictamente con el dominio público autorizado en CLOUDFLARE_PUBLIC_URL
            if (!allowedHost.isBlank() && !host.equals(allowedHost)) {
                return false;
            }

            // 6. Validar contra secuencias de path traversal
            String path = uri.getPath();
            if (path != null && (path.contains("..") || path.contains("//"))) {
                return false;
            }

            return true;
        } catch (Exception e) {
            log.debug("URL rechazada por fallo de análisis en SafeAssetUrlValidator: {}", url);
            return false;
        }
    }

    /**
     * Verifica si un host o IP corresponde a rangos privados, de bucle local o metadata (SSRF).
     */
    public boolean isPrivateOrLocalHost(String host) {
        if (host == null || host.isBlank()) {
            return true;
        }

        String normalized = host.toLowerCase().trim();

        if (normalized.equals("localhost") || normalized.endsWith(".localhost")
                || normalized.endsWith(".local") || normalized.endsWith(".internal")) {
            return true;
        }

        // Metadata de servicios Cloud (AWS, Azure, GCP, etc.)
        if (normalized.equals("169.254.169.254") || normalized.startsWith("169.254.")) {
            return true;
        }

        // Loopback / ANY
        if (normalized.startsWith("127.") || normalized.equals("0.0.0.0") || normalized.equals("::1")) {
            return true;
        }

        // RFC 1918 rangos privados IPv4:
        // 10.0.0.0/8
        if (normalized.startsWith("10.")) {
            return true;
        }
        // 192.168.0.0/16
        if (normalized.startsWith("192.168.")) {
            return true;
        }
        // 172.16.0.0/12 (172.16.* a 172.31.*)
        if (normalized.matches("^172\\.(1[6-9]|2[0-9]|3[0-1])\\..*")) {
            return true;
        }

        // IPv6 privadas / link-local / unique-local
        if (normalized.startsWith("fe80:") || normalized.startsWith("fc00:") || normalized.startsWith("fd00:")) {
            return true;
        }

        // Comprobación de resolución de dirección IP
        try {
            InetAddress addr = InetAddress.getByName(normalized);
            if (addr.isLoopbackAddress() || addr.isLinkLocalAddress() || addr.isSiteLocalAddress()
                    || addr.isAnyLocalAddress() || addr.isMulticastAddress()) {
                return true;
            }
        } catch (Exception ignored) {
            // Si no se puede resolver como IP o nombre, no se bloquea por InetAddress
        }

        return false;
    }
}
