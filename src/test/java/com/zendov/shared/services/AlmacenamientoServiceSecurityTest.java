package com.zendov.shared.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.RateLimitExceededException;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.shared.dtos.RespuestaSubidaRecurso;
import com.zendov.shared.enums.TipoRecurso;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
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

    @Mock
    private RateLimitingService rateLimitingService;

    private AlmacenamientoService service;

    private final UUID testUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AlmacenamientoService(s3Client, userRepository, securityHelper, tenantOwnershipGuard, rateLimitingService);
        ReflectionTestUtils.setField(service, "nombreBucket", "test-bucket");
        ReflectionTestUtils.setField(service, "urlPublicaBase", "https://cdn.zendovevents.com");
        ReflectionTestUtils.setField(service, "cuotaMaximaBytes", 52428800L);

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

    // =========================================================================
    // Tests M-25: Rate limiting, Cuotas por usuario, Desacople de @Transactional y Orden de operaciones
    // =========================================================================

    @Test
    @DisplayName("[M-25] Debe verificar rate limiting de subidas (20 subidas/min) por usuario")
    void testSubida_verificaRateLimitingPorUsuario() {
        UsersEntity usuario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Carlos")
                .apellidos("García")
                .build();
        when(userRepository.findById(testUserId)).thenReturn(Optional.of(usuario));

        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("archivo", "logo.png", "image/png", validPngBytes);

        RespuestaSubidaRecurso respuesta = service.procesarSubidaRecursoSeguro(file, TipoRecurso.LOGO_EMPRESA, null);

        assertNotNull(respuesta);
        verify(rateLimitingService).checkAllowed("upload:" + testUserId, 20);
    }

    @Test
    @DisplayName("[M-25] Debe bloquear la subida si el usuario excede el límite de tasa (RateLimitExceededException)")
    void testSubida_bloqueaPorRateLimitExcedido() {
        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("archivo", "logo.png", "image/png", validPngBytes);

        doThrow(new RateLimitExceededException("Demasiados intentos de subida. Espere 45 segundos.", 45))
                .when(rateLimitingService).checkAllowed("upload:" + testUserId, 20);

        assertThrows(RateLimitExceededException.class, () ->
                service.procesarSubidaRecursoSeguro(file, TipoRecurso.LOGO_EMPRESA, null));

        verify(s3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    @DisplayName("[M-25] Debe rechazar la subida si el usuario excede la cuota máxima de almacenamiento")
    void testSubida_bloqueaPorCuotaExcedida() {
        UsersEntity usuario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Carlos")
                .apellidos("García")
                .build();
        when(userRepository.findById(testUserId)).thenReturn(Optional.of(usuario));

        // Simular que el usuario ya tiene 52,428,800 bytes (50 MB) consumidos
        S3Object objetoGrande = S3Object.builder()
                .key("carlos-garcia-" + testUserId.toString().substring(0, 8) + "/logo/foto-previa.png")
                .size(52428800L)
                .build();
        ListObjectsV2Response respuestaListado = ListObjectsV2Response.builder()
                .contents(Collections.singletonList(objetoGrande))
                .isTruncated(false)
                .build();
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(respuestaListado);

        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("archivo", "logo.png", "image/png", validPngBytes);

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                service.subirArchivoSeguro(file, TipoRecurso.LOGO_EMPRESA, testUserId, null));

        assertTrue(ex.getMessage().contains("cuota máxima de almacenamiento"));
        verify(s3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    @DisplayName("[M-25] Debe sumar correctamente el espacio usado cuando ListObjectsV2 requiere paginación")
    void testCalculoCuota_soportaPaginacionConContinuationToken() {
        S3Object obj1 = S3Object.builder().key("prefijo/obj1.png").size(10_000_000L).build();
        S3Object obj2 = S3Object.builder().key("prefijo/obj2.png").size(15_000_000L).build();

        ListObjectsV2Response pagina1 = ListObjectsV2Response.builder()
                .contents(Collections.singletonList(obj1))
                .isTruncated(true)
                .nextContinuationToken("token-pagina-2")
                .build();

        ListObjectsV2Response pagina2 = ListObjectsV2Response.builder()
                .contents(Collections.singletonList(obj2))
                .isTruncated(false)
                .build();

        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(pagina1)
                .thenReturn(pagina2);

        long total = service.calcularAlmacenamientoUsadoPorUsuario("carlos-garcia-12345678");
        assertEquals(25_000_000L, total);
    }

    @Test
    @DisplayName("Si listObjectsV2 en R2 falla con S3Exception, debe devolver 503 Service Unavailable en lugar de 400")
    void testCalcularAlmacenamientoUsado_falloR2Lanza503() {
        S3Exception r2Error = (S3Exception) S3Exception.builder()
                .statusCode(403)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("AccessDenied").errorMessage("Access Denied").build())
                .message("Access Denied")
                .build();
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class))).thenThrow(r2Error);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.calcularAlmacenamientoUsadoPorUsuario("carlos-garcia-12345678"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
    }

    @Test
    @DisplayName("[M-25] Compensación: si falla el guardado en BD, debe borrar el archivo recién subido en R2 y NO borrar el logo anterior")
    void testSubidaLogo_compensacionPorFalloEnBdEliminaArchivoR2YConservaLogoAnterior() {
        String slugUsuario = "carlos-garcia-" + testUserId.toString().substring(0, 8);
        String logoAnteriorUrl = "https://cdn.zendovevents.com/" + slugUsuario + "/logo/logo-viejo.png";

        UsersEntity usuario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Carlos")
                .apellidos("García")
                .logoUrl(logoAnteriorUrl)
                .build();

        when(userRepository.findById(testUserId)).thenReturn(Optional.of(usuario));
        when(userRepository.save(any(UsersEntity.class))).thenThrow(new RuntimeException("Simulated database failure"));

        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("archivo", "logo.png", "image/png", validPngBytes);

        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                service.procesarSubidaRecursoSeguro(file, TipoRecurso.LOGO_EMPRESA, null));

        assertEquals("Simulated database failure", ex.getMessage());

        // Verificaciones críticas:
        // 1. Debe haber intentado subir el archivo
        verify(s3Client).putObject(any(PutObjectRequest.class), any(RequestBody.class));

        // 2. Debe haber llamado a deleteObject para eliminar el archivo recién subido (compensación)
        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(deleteCaptor.capture());

        DeleteObjectRequest deleteRequest = deleteCaptor.getValue();
        // El archivo borrado NO debe ser el logo anterior
        assertNotEquals(slugUsuario + "/logo/logo-viejo.png", deleteRequest.key());
        // El archivo borrado DEBE ser el nuevo archivo recién subido bajo el prefijo
        assertTrue(deleteRequest.key().startsWith(slugUsuario + "/logo/"));
        assertTrue(deleteRequest.key().endsWith(".png"));
    }

    @Test
    @DisplayName("[M-25] Exito: borra el logo anterior solo tras la confirmación del guardado en BD (afterCommit)")
    void testSubidaLogo_exitoBorraLogoAnteriorDespuesDelGuardado() {
        String slugUsuario = "carlos-garcia-" + testUserId.toString().substring(0, 8);
        String logoAnteriorUrl = "https://cdn.zendovevents.com/" + slugUsuario + "/logo/logo-viejo.png";

        UsersEntity usuario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Carlos")
                .apellidos("García")
                .logoUrl(logoAnteriorUrl)
                .build();

        when(userRepository.findById(testUserId)).thenReturn(Optional.of(usuario));

        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("archivo", "logo.png", "image/png", validPngBytes);

        RespuestaSubidaRecurso respuesta = service.procesarSubidaRecursoSeguro(file, TipoRecurso.LOGO_EMPRESA, null);

        assertNotNull(respuesta);
        verify(userRepository).save(any(UsersEntity.class));

        // Debe haber borrado el logo anterior
        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(deleteCaptor.capture());

        DeleteObjectRequest deleteRequest = deleteCaptor.getValue();
        assertEquals(slugUsuario + "/logo/logo-viejo.png", deleteRequest.key());
    }

    @Test
    @DisplayName("[M-25] Métodos de subida en AlmacenamientoService no deben tener @Transactional para evitar retener conexiones de BD durante I/O de R2")
    void testMetodosSubida_noTienenAnotacionTransactional() throws NoSuchMethodException {
        Method procesarSeguro = AlmacenamientoService.class.getMethod(
                "procesarSubidaRecursoSeguro", org.springframework.web.multipart.MultipartFile.class, TipoRecurso.class, UUID.class);
        assertNull(procesarSeguro.getAnnotation(Transactional.class),
                "procesarSubidaRecursoSeguro no debe tener @Transactional");

        Method subirLogo = AlmacenamientoService.class.getMethod(
                "subirLogoEmpresa", org.springframework.web.multipart.MultipartFile.class, UUID.class);
        assertNull(subirLogo.getAnnotation(Transactional.class),
                "subirLogoEmpresa no debe tener @Transactional");
    }

    @Test
    @DisplayName("[P-12] Cuota fail-closed: si listObjectsV2 falla en R2, rechaza la subida sin invocar putObject")
    void testCalculoCuota_fallaCerradoCuandoR2LanzaExcepcion() {
        UsersEntity usuario = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Carlos")
                .apellidos("García")
                .build();
        when(userRepository.findById(testUserId)).thenReturn(Optional.of(usuario));
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenThrow(software.amazon.awssdk.services.s3.model.S3Exception.builder()
                        .message("R2 timeout")
                        .build());

        byte[] validPngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("archivo", "logo.png", "image/png", validPngBytes);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.subirArchivoSeguro(file, TipoRecurso.LOGO_EMPRESA, testUserId, null));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
        assertTrue(ex.getReason() != null && ex.getReason().contains("cuota"));
        verify(s3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    @DisplayName("[P-12] Permite eliminar logo propio previo cuando el usuario cambió de nombre conservando su shortId")
    void testEliminarArchivoPorUrl_permiteBorrarLogoPropioTrasRenombrarUsuario() {
        UsersEntity propietarioRenombrado = UsersEntity.builder()
                .userId(testUserId)
                .nombre("Pedro Alberto")
                .apellidos("Ramirez")
                .build();

        String shortId = testUserId.toString().substring(0, 8);
        String urlNombreAnterior = "https://cdn.zendovevents.com/pedro-ramirez-" + shortId + "/logo/viejo.png";

        service.eliminarArchivoPorUrl(urlNombreAnterior, propietarioRenombrado);

        ArgumentCaptor<DeleteObjectRequest> captor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(captor.capture());
        assertEquals("pedro-ramirez-" + shortId + "/logo/viejo.png", captor.getValue().key());
    }
}
