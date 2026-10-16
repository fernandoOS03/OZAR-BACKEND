package com.goodNews.genesis.shared.enums;

import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Enumerador que centraliza los tipos de recursos almacenables en la plataforma,
 * definiendo la ruta/directorio de destino en Cloudflare R2 y las extensiones permitidas.
 */
@Getter
@RequiredArgsConstructor
public enum TipoRecurso {

    LOGO_EMPRESA("empresas/logos", Set.of("png", "jpg", "jpeg", "webp", "svg")),
    PERFIL_LOGO("empresas/logos", Set.of("png", "jpg", "jpeg", "webp", "svg")), // Alias de compatibilidad
    EVENTO_BANNER("eventos/banners", Set.of("png", "jpg", "jpeg", "webp")),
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
}
