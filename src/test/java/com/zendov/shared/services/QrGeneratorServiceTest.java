package com.zendov.shared.services;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;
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
    @DisplayName("generarQrPng debe generar QR con logo zendov, 300x300, legible y decodificable por ZXing")
    void generarQrPng_conParticipanteId_esLegibleYDecodificable() throws Exception {
        String participanteId = UUID.randomUUID().toString();

        byte[] qrBytes = qrGeneratorService.generarQrPng(participanteId, 300);

        assertNotNull(qrBytes);
        assertTrue(qrBytes.length > 0);

        BufferedImage qrImage = ImageIO.read(new ByteArrayInputStream(qrBytes));
        assertNotNull(qrImage, "La imagen generada debe ser un formato gráfico válido");
        assertEquals(300, qrImage.getWidth());
        assertEquals(300, qrImage.getHeight());

        LuminanceSource source = new BufferedImageLuminanceSource(qrImage);
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
        QRCodeReader reader = new QRCodeReader();
        Result resultadoDecodificado = reader.decode(bitmap);

        assertNotNull(resultadoDecodificado);
        assertEquals(participanteId, resultadoDecodificado.getText(),
                "El código QR con el isotipo zendov debe ser 100% decodificable al participanteId original");
    }

    @Test
    @DisplayName("generarQrBase64DataUri debe retornar un Data URI válido con prefijo data:image/png;base64,")
    void generarQrBase64DataUri_retornaDataUriValido() {
        String participanteId = UUID.randomUUID().toString();

        String dataUri = qrGeneratorService.generarQrBase64DataUri(participanteId, 300);

        assertNotNull(dataUri);
        assertTrue(dataUri.startsWith("data:image/png;base64,"),
                "El Data URI debe iniciar con 'data:image/png;base64,'");

        String base64Part = dataUri.substring("data:image/png;base64,".length());
        byte[] decoded = Base64.getDecoder().decode(base64Part);
        assertTrue(decoded.length > 0, "Los bytes decodificados deben ser no vacíos");
    }

    @Test
    @DisplayName("generarQrPng con contenido nulo debe lanzar IllegalArgumentException")
    void generarQrPng_contenidoNulo_lanzaExcepcion() {
        assertThrows(IllegalArgumentException.class,
                () -> qrGeneratorService.generarQrPng(null, 300));
    }

    @Test
    @DisplayName("generarQrPng con dimension 0 debe usar dimension por defecto 300px")
    void generarQrPng_dimension0_usaDimensionDefault() throws Exception {
        String participanteId = UUID.randomUUID().toString();
        byte[] qrBytes = qrGeneratorService.generarQrPng(participanteId, 0);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(qrBytes));
        assertEquals(300, img.getWidth());
        assertEquals(300, img.getHeight());
    }
}
