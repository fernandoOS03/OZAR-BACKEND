package com.zendov.shared.enums;

import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Enumerador que centraliza los tipos de recursos almacenables en la plataforma,
 * definiendo la ruta/directorio de destino en Cloudflare R2 y las extensiones permitidas.
 * Se prohíbe explícitamente SVG (.svg) para mitigar vectores de Stored XSS.
 */
@Getter
@RequiredArgsConstructor
public enum TipoRecurso {

    LOGO_EMPRESA("empresas/logos", Set.of("png", "jpg", "jpeg", "webp")),
    PERFIL_LOGO("empresas/logos", Set.of("png", "jpg", "jpeg", "webp")), // Alias de compatibilidad
    EVENTO_BANNER("eventos/banners", Set.of("png", "jpg", "jpeg", "webp")),
    LOGO_EVENTO("eventos/logos", Set.of("png", "jpg", "jpeg", "webp")),
    FOTOCHECK_BACKGROUND("eventos/fotochecks", Set.of("png", "jpg", "jpeg", "webp")),
    COMPROBANTE_PAGO("pagos/comprobantes", Set.of("pdf")),
    GUIA_PDF("guias/documentos", Set.of("pdf"));

    private final String directorioDestino;
    private final Set<String> extensionesPermitidas;

    /**
     * Valida si una extensión dada está admitida para este tipo de recurso.
     *
     * @param extension Extensión normalizada sin punto y en minúsculas.
     * @return true si es admitida, false en caso contrario.
     */
    public boolean esExtensionPermitida(String extension) {
        if (extension == null || extension.isBlank()) {
            return false;
        }
        return extensionesPermitidas.contains(extension.toLowerCase());
    }

    public boolean esRecursoEvento() {
        return this == EVENTO_BANNER || this == LOGO_EVENTO || this == FOTOCHECK_BACKGROUND;
    }

    public boolean esComprobante() {
        return this == COMPROBANTE_PAGO;
    }
}
