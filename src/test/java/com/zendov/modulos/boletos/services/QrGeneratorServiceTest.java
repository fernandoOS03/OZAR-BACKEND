package com.zendov.modulos.boletos.services;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.LuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

class QrGeneratorServiceTest {

    private QrGeneratorService qrGeneratorService;

    @BeforeEach
    void setUp() {
        qrGeneratorService = new QrGeneratorService();
    }

    @Test
    @DisplayName("Debe generar QR con logo zendov y ser 100% legible y decodificable por ZXing")
    void generarQr_conIdentificadorzendov_esLegibleYDecodificable() throws Exception {
        String uuidParticipante = UUID.randomUUID().toString();

        byte[] qrBytes = qrGeneratorService.generarQr(uuidParticipante);

        assertNotNull(qrBytes);
        assertTrue(qrBytes.length > 0);

        // 1. Validar que es una imagen PNG de 300x300
        BufferedImage qrImage = ImageIO.read(new ByteArrayInputStream(qrBytes));
        assertNotNull(qrImage, "La imagen generada debe ser un formato gráfico válido");
        assertEquals(300, qrImage.getWidth());
        assertEquals(300, qrImage.getHeight());

        // 2. Validar que la tolerancia a errores H permite decodificar el UUID sin
        // perder datos
        LuminanceSource source = new BufferedImageLuminanceSource(qrImage);
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
        QRCodeReader reader = new QRCodeReader();
        Result resultadoDecodificado = reader.decode(bitmap);

        assertNotNull(resultadoDecodificado);
        assertEquals(uuidParticipante, resultadoDecodificado.getText(),
                "El código QR con el isotipo zendov debe ser 100% decodificable al UUID original");
    }
}
