package com.zendov.modulos.boletos.services;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;

import javax.imageio.ImageIO;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class QrGeneratorService {

    // Resolución alta para nitidez en PDFs y pantallas móviles
    private static final int QR_SIZE_PX = 300;
    private static final String QR_FORMAT = "PNG";
    private static final String PATH_LOGO_zendov = "static/imagenes/logo-zendov.png";

    // Paleta de identidad zendov Events
    private static final Color COLOR_zendov_GREEN = new Color(0, 200, 83); // #00C853
    private static final Color COLOR_BORDER_SUBTLE = new Color(226, 232, 240); // #E2E8F0

    /**
     * Genera un código QR de alta resolución con el isotipo de la marca zendov
     * incrustado en el centro como identificador visual de autenticidad.
     *
     * @param contenido Contenido textual a codificar (UUID del participante)
     * @return Arreglo de bytes en formato PNG del QR generado
     */
    public byte[] generarQr(String contenido) {
        return generarQrConLogo(contenido);
    }

    /**
     * Genera el código QR aplicando nivel H de corrección de errores (hasta 30% de
     * redundancia)
     * para permitir que el badge central de zendov no degrade la lectura del
     * escáner móvil.
     *
     * @param contenido Valor a codificar (ej. ID/UUID del participante)
     * @return Arreglo de bytes del código QR con isotipo zendov
     */
    public byte[] generarQrConLogo(String contenido) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H);
            hints.put(EncodeHintType.MARGIN, 1);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");

            QRCodeWriter qrWriter = new QRCodeWriter();
            BitMatrix bitMatrix = qrWriter.encode(contenido, BarcodeFormat.QR_CODE, QR_SIZE_PX, QR_SIZE_PX, hints);

            BufferedImage qrImage = MatrixToImageWriter.toBufferedImage(bitMatrix);

            // Superponer el isotipo zendov en el centro de la matriz
            incrustarIdentificadorzendov(qrImage);

            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            ImageIO.write(qrImage, QR_FORMAT, outputStream);

            return outputStream.toByteArray();

        } catch (WriterException | IOException e) {
            log.error("Error al generar QR con identificador zendov para contenido '{}': {}", contenido, e.getMessage(),
                    e);
            throw new RuntimeException("No se pudo generar el código QR con identificador zendov", e);
        }
    }

    /**
     * Dibuja un badge central con zona de silencio blanca y el isotipo de zendov
     * (cápsulas verdes inclinadas a 32° oficiales de la suite zendov / Zendov
     * Scanner).
     */
    private void incrustarIdentificadorzendov(BufferedImage qrImage) {
        int qrWidth = qrImage.getWidth();
        int qrHeight = qrImage.getHeight();

        // El badge ocupa ~23% del QR (seguro para nivel H de tolerancia)
        int badgeSize = (int) (qrWidth * 0.23);
        int badgeX = (qrWidth - badgeSize) / 2;
        int badgeY = (qrHeight - badgeSize) / 2;
        int cornerRadius = (int) (badgeSize * 0.35);

        Graphics2D g2 = qrImage.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            // 1. Zona de silencio blanca para aislar el logo de los módulos del QR
            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Float(badgeX, badgeY, badgeSize, badgeSize, cornerRadius, cornerRadius));

            // Borde sutil delimitador
            g2.setColor(COLOR_BORDER_SUBTLE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new RoundRectangle2D.Float(badgeX, badgeY, badgeSize, badgeSize, cornerRadius, cornerRadius));

            // 2. Intentar cargar logo oficial desde archivo si existe
            boolean logoDibujado = false;
            try {
                ClassPathResource resource = new ClassPathResource(PATH_LOGO_zendov);
                if (resource.exists()) {
                    try (InputStream is = resource.getInputStream()) {
                        BufferedImage logoImg = ImageIO.read(is);
                        if (logoImg != null) {
                            int logoPadding = (int) (badgeSize * 0.16);
                            int logoTargetSize = badgeSize - (logoPadding * 2);
                            int logoX = badgeX + logoPadding;
                            int logoY = badgeY + logoPadding;
                            g2.drawImage(logoImg, logoX, logoY, logoTargetSize, logoTargetSize, null);
                            logoDibujado = true;
                        }
                    }
                }
            } catch (Exception ex) {
                log.debug("No se pudo cargar {} desde classpath, usando renderizado vectorial zendov: {}",
                        PATH_LOGO_zendov, ex.getMessage());
            }

            // 3. Fallback vectorial nativo: Renderizar el Isotipo zendov (3 cápsulas verdes
            // inclinadas)
            if (!logoDibujado) {
                dibujarIsotipoVectorialzendov(g2, badgeX, badgeY, badgeSize);
            }

        } finally {
            g2.dispose();
        }
    }

    /**
     * Dibuja vectorialmente las 3 cápsulas características de zendov / Zendov
     * Scanner
     * con inclinación de 32 grados en color verde esmeralda (#00C853).
     */
    private void dibujarIsotipoVectorialzendov(Graphics2D g2, int badgeX, int badgeY, int badgeSize) {
        float centerX = badgeX + (badgeSize / 2.0f);
        float centerY = badgeY + (badgeSize / 2.0f);

        // Escala normalizada respecto a una cuadrícula de 34px
        float scale = badgeSize / 48.0f;

        AffineTransform transformOriginal = g2.getTransform();
        try {
            // Trasladar al centro del badge
            g2.translate(centerX - (14.0f * scale), centerY - (14.0f * scale));

            g2.setColor(COLOR_zendov_GREEN);

            // Cápsula 1 (izquierda)
            AffineTransform t1 = new AffineTransform();
            t1.translate(2.5f * scale, 9.0f * scale);
            t1.rotate(Math.toRadians(32.0));
            Graphics2D g1 = (Graphics2D) g2.create();
            g1.transform(t1);
            g1.fill(new RoundRectangle2D.Float(0, 0, 7.5f * scale, 17.0f * scale, 4.0f * scale, 4.0f * scale));
            g1.dispose();

            // Cápsula 2 (centro, principal más alta)
            AffineTransform t2 = new AffineTransform();
            t2.translate(10.5f * scale, 2.5f * scale);
            t2.rotate(Math.toRadians(32.0));
            Graphics2D gC = (Graphics2D) g2.create();
            gC.transform(t2);
            gC.fill(new RoundRectangle2D.Float(0, 0, 7.5f * scale, 25.0f * scale, 4.0f * scale, 4.0f * scale));
            gC.dispose();

            // Cápsula 3 (derecha)
            AffineTransform t3 = new AffineTransform();
            t3.translate(18.5f * scale, 11.0f * scale);
            t3.rotate(Math.toRadians(32.0));
            Graphics2D g3 = (Graphics2D) g2.create();
            g3.transform(t3);
            g3.fill(new RoundRectangle2D.Float(0, 0, 7.5f * scale, 14.5f * scale, 4.0f * scale, 4.0f * scale));
            g3.dispose();

        } finally {
            g2.setTransform(transformOriginal);
        }
    }
}
