package com.zendov.modulos.reportes.services;

import com.zendov.modulos.reportes.dtos.ResolvedLogo;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Genera de forma determinista el logotipo oficial de Zendov en PNG de alta resolución
 * (tickets cruzados #171615 + #00A35C junto al wordmark "zendov") y lo cachea en memoria.
 */
public final class ZendovBrandLogoGenerator {

    public static final String ORIGEN_ZENDOV = "ZENDOV";

    private static final int WIDTH = 320;
    private static final int HEIGHT = 80;
    private static final Color COLOR_DARK = new Color(0x17, 0x16, 0x15);
    private static final Color COLOR_EMERALD = new Color(0x00, 0xA3, 0x5C);
    private static final Color COLOR_WHITE = Color.WHITE;
    private static final Color COLOR_SOFT_STROKE = new Color(255, 255, 255, 90);

    private static volatile ResolvedLogo cachedLogo;

    private ZendovBrandLogoGenerator() {
    }

    public static ResolvedLogo getLogo() {
        ResolvedLogo current = cachedLogo;
        if (current != null) {
            return current;
        }
        synchronized (ZendovBrandLogoGenerator.class) {
            if (cachedLogo == null) {
                cachedLogo = renderLogo();
            }
            return cachedLogo;
        }
    }

    private static ResolvedLogo renderLogo() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            drawTicketsIcon(g);
            drawWordmark(g);
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(image, "PNG", baos);
            return new ResolvedLogo(baos.toByteArray(), WIDTH, HEIGHT, ORIGEN_ZENDOV);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el logotipo oficial de Zendov", e);
        }
    }

    private static void drawTicketsIcon(Graphics2D g) {
        AffineTransform original = g.getTransform();

        // Escala de viewBox 32x32 -> ~68x68 centrado verticalmente
        double scale = 2.125;
        double offsetX = 4.0;
        double offsetY = 6.0;
        g.translate(offsetX, offsetY);
        g.scale(scale, scale);

        // Ticket Posterior (-28 grados)
        AffineTransform backTransform = g.getTransform();
        g.rotate(Math.toRadians(-28), 16, 16);
        RoundRectangle2D.Double backRect = new RoundRectangle2D.Double(7, 10, 18, 12, 5, 5);
        g.setColor(COLOR_DARK);
        g.fill(backRect);
        g.setStroke(new BasicStroke(0.8f));
        g.setColor(COLOR_SOFT_STROKE);
        g.draw(backRect);
        g.setTransform(backTransform);

        // Ticket Frontal (+28 grados)
        AffineTransform frontTransform = g.getTransform();
        g.rotate(Math.toRadians(28), 16, 16);
        RoundRectangle2D.Double frontRect = new RoundRectangle2D.Double(7, 10, 18, 12, 5, 5);
        g.setColor(COLOR_EMERALD);
        g.fill(frontRect);
        g.setStroke(new BasicStroke(1.0f));
        g.setColor(COLOR_WHITE);
        g.draw(frontRect);

        g.fill(new Ellipse2D.Double(14.8, 11.3, 2.4, 2.4));
        g.fill(new Ellipse2D.Double(14.8, 18.3, 2.4, 2.4));
        g.setStroke(new BasicStroke(0.75f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{1.2f, 1.2f}, 0f));
        g.drawLine(9, 16, 23, 16);
        g.setTransform(frontTransform);

        g.setTransform(original);
    }

    private static void drawWordmark(Graphics2D g) {
        Font font = loadWordmarkFont(48f);
        g.setFont(font);
        g.setColor(COLOR_DARK);
        FontMetrics metrics = g.getFontMetrics();
        int textX = 82;
        int textY = ((HEIGHT - metrics.getHeight()) / 2) + metrics.getAscent() - 2;
        g.drawString("zendov", textX, textY);
    }

    private static Font loadWordmarkFont(float size) {
        try (InputStream is = ZendovBrandLogoGenerator.class.getResourceAsStream("/fonts/LiberationSans-Bold.ttf")) {
            if (is != null) {
                return Font.createFont(Font.TRUETYPE_FONT, is).deriveFont(Font.BOLD, size);
            }
        } catch (Exception ignored) {
            // Respaldo a fuente sans-serif estándar si no estuviera disponible
        }
        return new Font(Font.SANS_SERIF, Font.BOLD, Math.round(size));
    }
}
