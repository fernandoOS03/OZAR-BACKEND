package com.zendov.modulos.reportes.services;

import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.reportes.dtos.ResolvedLogo;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.util.Optional;

/**
 * Resuelve el logotipo que aparece en la esquina superior derecha de los reportes.
 * Prioriza el logo de perfil del organizador y usa el logo oficial de Zendov como respaldo.
 */
@Slf4j
@Service
public class ReportLogoResolverService {

    public static final String ORIGEN_PERFIL = "PERFIL_ORGANIZADOR";

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    private static final int MAX_LOGO_BYTES = 10 * 1024 * 1024;
    private static final int MAX_TARGET_WIDTH = 400;

    private final UserRepository userRepository;
    private final SafeAssetUrlValidator safeAssetUrlValidator;

    @Autowired
    public ReportLogoResolverService(
            UserRepository userRepository,
            @Autowired(required = false) SafeAssetUrlValidator safeAssetUrlValidator
    ) {
        this.userRepository = userRepository;
        this.safeAssetUrlValidator = safeAssetUrlValidator;
    }

    public ResolvedLogo resolverLogoEvento(EventoEntity evento) {
        if (evento == null || evento.getOrganizadorId() == null) {
            return ZendovBrandLogoGenerator.getLogo();
        }

        Optional<UsersEntity> usuarioOpt = userRepository.findById(evento.getOrganizadorId());
        if (usuarioOpt.isEmpty()) {
            return ZendovBrandLogoGenerator.getLogo();
        }

        String logoUrl = usuarioOpt.get().getLogoUrl();
        if (logoUrl == null || logoUrl.isBlank()) {
            return ZendovBrandLogoGenerator.getLogo();
        }

        if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(logoUrl)) {
            log.warn("[ReportLogoResolverService] URL de logo bloqueada por SafeAssetUrlValidator: {}", logoUrl);
            return ZendovBrandLogoGenerator.getLogo();
        }

        byte[] rawBytes = descargarImagen(logoUrl);
        if (rawBytes == null || rawBytes.length == 0) {
            return ZendovBrandLogoGenerator.getLogo();
        }

        ResolvedLogo normalized = normalizarAPng(rawBytes);
        return normalized != null ? normalized : ZendovBrandLogoGenerator.getLogo();
    }

    protected byte[] descargarImagen(String logoUrl) {
        HttpURLConnection httpConn = null;
        try {
            URI uri = URI.create(logoUrl.trim());
            URLConnection conn = uri.toURL().openConnection();
            if (!(conn instanceof HttpURLConnection hConn)) {
                return null;
            }
            httpConn = hConn;
            httpConn.setInstanceFollowRedirects(false);
            httpConn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            httpConn.setReadTimeout(READ_TIMEOUT_MS);

            int status = httpConn.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                log.warn("[ReportLogoResolverService] Respuesta HTTP {} al descargar logo {}", status, logoUrl);
                return null;
            }

            try (InputStream in = httpConn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_LOGO_BYTES) {
                        log.warn("[ReportLogoResolverService] Logo excede tamaño máximo ({} bytes): {}", MAX_LOGO_BYTES, logoUrl);
                        return null;
                    }
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            }
        } catch (Exception e) {
            log.warn("[ReportLogoResolverService] No se pudo descargar logo '{}': {}", logoUrl, e.getMessage());
            return null;
        } finally {
            if (httpConn != null) {
                httpConn.disconnect();
            }
        }
    }

    ResolvedLogo normalizarAPng(byte[] rawBytes) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(rawBytes)) {
            BufferedImage decoded = ImageIO.read(bais);
            if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
                return null;
            }

            BufferedImage target = decoded;
            int width = decoded.getWidth();
            int height = decoded.getHeight();
            if (width > MAX_TARGET_WIDTH) {
                int scaledHeight = Math.max(1, (int) Math.round((double) height * MAX_TARGET_WIDTH / width));
                BufferedImage resized = new BufferedImage(MAX_TARGET_WIDTH, scaledHeight, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = resized.createGraphics();
                try {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.drawImage(decoded, 0, 0, MAX_TARGET_WIDTH, scaledHeight, null);
                } finally {
                    g.dispose();
                }
                target = resized;
                width = MAX_TARGET_WIDTH;
                height = scaledHeight;
            }

            try (ByteArrayOutputStream pngOut = new ByteArrayOutputStream()) {
                ImageIO.write(target, "PNG", pngOut);
                return new ResolvedLogo(pngOut.toByteArray(), width, height, ORIGEN_PERFIL);
            }
        } catch (Exception e) {
            log.warn("[ReportLogoResolverService] Falló la decodificación de logo: {}", e.getMessage());
            return null;
        }
    }
}
