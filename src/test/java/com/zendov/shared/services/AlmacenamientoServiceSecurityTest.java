package com.zendov.shared.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.shared.enums.TipoRecurso;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AlmacenamientoServiceSecurityTest {

    @Mock
    private S3Client s3Client;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SecurityHelper securityHelper;

    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    private AlmacenamientoService service;

    private final UUID testUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AlmacenamientoService(s3Client, userRepository, securityHelper, tenantOwnershipGuard);
        ReflectionTestUtils.setField(service, "nombreBucket", "test-bucket");
        ReflectionTestUtils.setField(service, "urlPublicaBase", "https://cdn.zendovevents.com");

        CustomUserDetails userDetails = new CustomUserDetails(testUserId, "test@zendov.com");
        lenient().when(securityHelper.getCurrentUser()).thenReturn(userDetails);
        lenient().when(securityHelper.getCurrentUserId()).thenReturn(testUserId);
    }

    @Test
    @DisplayName("Debe rechazar archivos SVG (.svg) para evitar vectores de Stored XSS")
    void testRechazarArchivosSvg() {
        byte[] svgContent = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes();
        MockMultipartFile svgFile = new MockMultipartFile(
                "archivo",
                "malicious.svg",
                "image/svg+xml",
                svgContent);

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                service.subirArchivoSeguro(svgFile, TipoRecurso.LOGO_EMPRESA, testUserId, null));

        assertTrue(ex.getMessage().contains("SVG no está permitido") || ex.getMessage().contains("no está permitida"));
    }

    @Test
    @DisplayName("Debe rechazar ejecutables renombrados a .png (sin cabecera binaria Magic Bytes de PNG)")
    void testRechazarEjecutableRenombradoComoPng() {
        // Cabecera binaria MZ (ejecutable PE de Windows)
        byte[] exeContent = new byte[] {
                0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00, 0x04, 0x00, 0x00, 0x00
        };

        MockMultipartFile fakePng = new MockMultipartFile(
                "archivo",
                "payload.png",
                "image/png",
                exeContent);

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                service.subirArchivoSeguro(fakePng, TipoRecurso.LOGO_EMPRESA, testUserId, null));

        assertTrue(ex.getMessage().contains("Cabecera binaria inválida") || ex.getMessage().contains("no coincide con el formato binario"));
    }

    @Test
    @DisplayName("Debe detectar correctamente PNG con Magic Bytes válidos (89 50 4E 47)")
    void testDetectarMagicBytesPng() {
        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile validPng = new MockMultipartFile("archivo", "test.png", "image/png", validPngBytes);

        AlmacenamientoService.DetectedFileType tipo = service.detectarTipoPorMagicBytes(validPng);
        assertEquals(AlmacenamientoService.DetectedFileType.PNG, tipo);
        assertEquals("image/png", tipo.getMimeType());
    }

    @Test
    @DisplayName("Debe detectar correctamente JPEG con Magic Bytes válidos (FF D8 FF)")
    void testDetectarMagicBytesJpeg() {
        byte[] validJpegBytes = new byte[] {
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01
        };
        MockMultipartFile validJpeg = new MockMultipartFile("archivo", "test.jpg", "image/jpeg", validJpegBytes);

        AlmacenamientoService.DetectedFileType tipo = service.detectarTipoPorMagicBytes(validJpeg);
        assertEquals(AlmacenamientoService.DetectedFileType.JPEG, tipo);
        assertEquals("image/jpeg", tipo.getMimeType());
    }

    @Test
    @DisplayName("Debe detectar correctamente WEBP con Magic Bytes válidos (RIFF....WEBP)")
    void testDetectarMagicBytesWebp() {
        byte[] validWebpBytes = new byte[] {
                0x52, 0x49, 0x46, 0x46, 0x20, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50
        };
        MockMultipartFile validWebp = new MockMultipartFile("archivo", "test.webp", "image/webp", validWebpBytes);

        AlmacenamientoService.DetectedFileType tipo = service.detectarTipoPorMagicBytes(validWebp);
        assertEquals(AlmacenamientoService.DetectedFileType.WEBP, tipo);
        assertEquals("image/webp", tipo.getMimeType());
    }

    @Test
    @DisplayName("Debe rechazar archivo PDF cuando se intenta subir como imagen de logo")
    void testRechazarPdfEnRecursoDeImagen() {
        byte[] pdfBytes = new byte[] {
                0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x35, 0x0A, 0x25, (byte) 0xD0, (byte) 0xD4
        };
        // 1. PDF camuflado con extensión .png
        MockMultipartFile fakePng = new MockMultipartFile("archivo", "logo.png", "image/png", pdfBytes);
        BadRequestException exFake = assertThrows(BadRequestException.class, () ->
                service.subirArchivoSeguro(fakePng, TipoRecurso.LOGO_EMPRESA, testUserId, null));
        assertTrue(exFake.getMessage().contains("Los archivos PDF solo están permitidos para comprobantes"));

        // 2. PDF directo con extensión .pdf
        MockMultipartFile pdfFile = new MockMultipartFile("archivo", "doc.pdf", "application/pdf", pdfBytes);
        BadRequestException exPdf = assertThrows(BadRequestException.class, () ->
                service.subirArchivoSeguro(pdfFile, TipoRecurso.LOGO_EMPRESA, testUserId, null));
        assertTrue(exPdf.getMessage().contains("no está permitida para LOGO_EMPRESA"));
    }

    @Test
    @DisplayName("Debe generar slug sanitizado con nombre, apellido y sufijo corto de UUID")
    void testGenerarDirectorioUsuario() {
        UsersEntity usuario = UsersEntity.builder()
                .userId(UUID.fromString("8e1b6f04-8b62-4217-b649-6e3e1cb16010"))
                .nombre("José María")
                .apellidos("Pérez López")
                .build();

        String directorio = service.generarDirectorioUsuario(usuario);
        assertEquals("jose-maria-perez-lopez-8e1b6f04", directorio);

        // Sin apellidos
        UsersEntity usuarioSinApellido = UsersEntity.builder()
                .userId(UUID.fromString("8e1b6f04-8b62-4217-b649-6e3e1cb16010"))
                .nombre("Fernando")
                .apellidos(null)
                .build();
        assertEquals("fernando-8e1b6f04", service.generarDirectorioUsuario(usuarioSinApellido));
    }

    @Test
    @DisplayName("Debe subir logo y banner en la estructura solicitada: {usuario}/logo y {usuario}/banners")
    void testSubirEnEstructuraCorrecta() {
        UsersEntity usuario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Carlos")
                .apellidos("García")
                .build();

        when(userRepository.findById(testUserId)).thenReturn(Optional.of(usuario));

        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile validPng = new MockMultipartFile("archivo", "logo.png", "image/png", validPngBytes);

        String urlRetornada = service.subirArchivoSeguro(validPng, TipoRecurso.LOGO_EMPRESA, testUserId, null);

        ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(captor.capture(), any(RequestBody.class));

        PutObjectRequest putRequest = captor.getValue();
        assertEquals("test-bucket", putRequest.bucket());
        String expectedPrefix = "carlos-garcia-" + testUserId.toString().substring(0, 8) + "/logo/";
        assertTrue(putRequest.key().startsWith(expectedPrefix));
        assertTrue(putRequest.key().endsWith(".png"));
        assertTrue(urlRetornada.contains(expectedPrefix));
    }

    @Test
    @DisplayName("Debe subir banner de evento validando pertenencia y generando ruta {usuario}/banners/{uuid}.{ext}")
    void testSubirEventoBannerConValidacionPertenencia() {
        UUID eventoId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Ana")
                .apellidos("Torres")
                .build();

        when(userRepository.findById(testUserId)).thenReturn(Optional.of(usuario));

        byte[] validWebpBytes = new byte[] {
                0x52, 0x49, 0x46, 0x46, 0x20, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50
        };
        MockMultipartFile bannerFile = new MockMultipartFile("archivo", "banner.webp", "image/webp", validWebpBytes);

        String urlRetornada = service.subirArchivoSeguro(bannerFile, TipoRecurso.EVENTO_BANNER, testUserId, eventoId);

        verify(tenantOwnershipGuard).assertUserOwnsEvento(eventoId, testUserId);

        ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(captor.capture(), any(RequestBody.class));

        PutObjectRequest putRequest = captor.getValue();
        assertEquals("test-bucket", putRequest.bucket());
        String expectedPrefix = "ana-torres-" + testUserId.toString().substring(0, 8) + "/banners/";
        assertTrue(putRequest.key().startsWith(expectedPrefix));
        assertTrue(putRequest.key().endsWith(".webp"));
        assertTrue(urlRetornada.contains(expectedPrefix));
    }

    // =========================================================================
    // Tests C-01: Borrado arbitrario de objetos en R2 mediante logoUrl sin validar
    // =========================================================================

    @Test
    @DisplayName("[C-01] eliminarArchivoPorUrl debe rechazar URL que no empieza por la base pública configurada")
    void testEliminarArchivoPorUrl_rechazaUrlExterna() {
        UsersEntity propietario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Pedro")
                .apellidos("Ramirez")
                .build();

        // URL de otro tenant/bucket externo: no empieza por https://cdn.zendovevents.com
        String urlExterna = "https://cdn.otro-proveedor.com/pedro-ramirez-" + testUserId.toString().substring(0, 8) + "/logo/foto.png";
        service.eliminarArchivoPorUrl(urlExterna, propietario);

        // No debe llamar a s3Client.deleteObject en ningún caso
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("[C-01] eliminarArchivoPorUrl debe rechazar clave de otro usuario aunque comience por la base pública")
    void testEliminarArchivoPorUrl_rechazaClaveDeOtroUsuario() {
        UsersEntity victima = UsersEntity.builder()
                .userId(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"))
                .nombre("Maria")
                .apellidos("Lopez")
                .build();

        UsersEntity atacante = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Pedro")
                .apellidos("Ramirez")
                .build();

        // URL del logo de la víctima (colgando del CDN correcto)
        String urlVictima = "https://cdn.zendovevents.com/maria-lopez-aaaaaaaa/logo/logo-victima.png";

        // El atacante intenta borrar el logo de la víctima pasando su propietario (el atacante)
        service.eliminarArchivoPorUrl(urlVictima, atacante);

        // No debe llamar a s3Client.deleteObject
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("[C-01] eliminarArchivoPorUrl debe rechazar clave con path traversal (..)")
    void testEliminarArchivoPorUrl_rechazaPathTraversal() {
        UsersEntity propietario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Pedro")
                .apellidos("Ramirez")
                .build();

        String prefijoPropio = service.generarDirectorioUsuario(propietario);
        // Clave con path traversal que sale del directorio del usuario
        String urlTraversal = "https://cdn.zendovevents.com/" + prefijoPropio + "/../maria-lopez-aaaaaaaa/logo/logo-victima.png";

        service.eliminarArchivoPorUrl(urlTraversal, propietario);

        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("[C-01] eliminarArchivoPorUrl debe ejecutar el borrado solo cuando la clave pertenece al propietario")
    void testEliminarArchivoPorUrl_borraCorrectamenteClavePropietario() {
        UsersEntity propietario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Pedro")
                .apellidos("Ramirez")
                .build();

        String prefijoPropio = service.generarDirectorioUsuario(propietario);
        String urlPropia = "https://cdn.zendovevents.com/" + prefijoPropio + "/logo/mi-logo.png";

        service.eliminarArchivoPorUrl(urlPropia, propietario);

        ArgumentCaptor<DeleteObjectRequest> captor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(captor.capture());

        DeleteObjectRequest req = captor.getValue();
        assertEquals("test-bucket", req.bucket());
        assertEquals(prefijoPropio + "/logo/mi-logo.png", req.key());
    }
}
