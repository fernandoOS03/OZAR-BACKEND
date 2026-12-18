package com.zendov.modulos.reportes.dtos;

public record ResolvedLogo(
        byte[] pngBytes,
        int width,
        int height,
        String origen
) {
}
