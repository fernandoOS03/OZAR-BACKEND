package com.zendov.shared.services;

import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.shared.dtos.RespuestaSubidaRecurso;
import com.zendov.shared.enums.TipoRecurso;

import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

/**
 * Servicio centralizado para la gestión de almacenamiento de archivos en Cloudflare R2
 * mediante el cliente S3, con validación estricta de Magic Bytes, prevención de Stored XSS
 * y aislamiento multi-inquilino.
 */
@Slf4j
@Service
public class AlmacenamientoService {

    public enum DetectedFileType {
        PNG("image/png", "png"),
        JPEG("image/jpeg", "jpg"),
        WEBP("image/webp", "webp"),
        PDF("application/pdf", "pdf");

        private final String mimeType;
        private final String primaryExtension;

        DetectedFileType(String mimeType, String primaryExtension) {
            this.mimeType = mimeType;
            this.primaryExtension = primaryExtension;
        }

        public String getMimeType() {
            return mimeType;
        }

        public String getPrimaryExtension() {
            return primaryExtension;
        }
    }

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final UserRepository userRepository;
    private final SecurityHelper securityHelper;
    private final TenantOwnershipGuard tenantOwnershipGuard;
    private final RateLimitingService rateLimitingService;
    private final TransactionTemplate transactionTemplate;

    @Value("${cloudflare.r2.bucket-name}")
    private String nombreBucket;

    @Value("${cloudflare.r2.public-url}")
    private String urlPublicaBase;

    @Value("${almacenamiento.cuota-maxima-bytes:52428800}")
    private long cuotaMaximaBytes = 52428800L;

    @Autowired
    public AlmacenamientoService(
            S3Client s3Client,
            @Autowired(required = false) S3Presigner s3Presigner,
            UserRepository userRepository,
            SecurityHelper securityHelper,
            TenantOwnershipGuard tenantOwnershipGuard,
            RateLimitingService rateLimitingService,
            @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.userRepository = userRepository;
        this.securityHelper = securityHelper;
        this.tenantOwnershipGuard = tenantOwnershipGuard;
        this.rateLimitingService = rateLimitingService != null ? rateLimitingService : new RateLimitingService();
        if (transactionManager != null) {
            this.transactionTemplate = new TransactionTemplate(transactionManager);
            this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        } else {
            this.transactionTemplate = null;
        }
    }

    public AlmacenamientoService(
            S3Client s3Client,
            UserRepository userRepository,
            SecurityHelper securityHelper,
            TenantOwnershipGuard tenantOwnershipGuard) {
        this(s3Client, null, userRepository, securityHelper, tenantOwnershipGuard, new RateLimitingService(), null);
    }

    public AlmacenamientoService(
            S3Client s3Client,
            UserRepository userRepository,
            SecurityHelper securityHelper,
            TenantOwnershipGuard tenantOwnershipGuard,
            RateLimitingService rateLimitingService) {
        this(s3Client, null, userRepository, securityHelper, tenantOwnershipGuard, rateLimitingService, null);
    }

    /**
     * Sube un archivo a Cloudflare R2 aplicando validaciones de cabeceras binarias (magic bytes),
     * asignando el Content-Type estático del servidor y prefijando la clave por tenantId o userId.
     */
    public String subirArchivoSeguro(MultipartFile archivo, TipoRecurso tipoRecurso, UUID userId, UUID eventoId) {
        if (userId == null) {
            throw new BadRequestException("El identificador del usuario es obligatorio para almacenar este recurso");
        }

        if (tipoRecurso != null && tipoRecurso.esRecursoEvento()) {
            tenantOwnershipGuard.assertUserOwnsEvento(eventoId, userId);
        }

        return ejecutarSubidaValidada(archivo, tipoRecurso, userId);
    }

    /**
     * Sube el banner de un evento recién creado antes de persistirlo en BD.
     * No exige eventoId previo porque forma parte del flujo atómico de creación;
     * la autorización del usuario autenticado es validada previamente por el flujo de creación.
     */
    public String subirBannerNuevoEvento(MultipartFile archivo, UUID userId) {
        if (userId == null) {
            throw new BadRequestException("El identificador del usuario es obligatorio para almacenar este recurso");
        }

        if (rateLimitingService != null) {
            rateLimitingService.checkAllowed("upload:" + userId, 20);
        }

        return ejecutarSubidaValidada(archivo, TipoRecurso.EVENTO_BANNER, userId);
    }

    private String ejecutarSubidaValidada(MultipartFile archivo, TipoRecurso tipoRecurso, UUID userId) {
        validarArchivo(archivo, tipoRecurso);

        // 1. Validar extensión declarada (prohibiendo SVG)
        String extensionDeclarada = sanitizarYValidarExtension(archivo.getOriginalFilename(), tipoRecurso);

        // 2. Validar Magic Bytes binarios reales del InputStream
        DetectedFileType tipoDetectado = detectarTipoPorMagicBytes(archivo);

        // 3. Verificar coherencia entre tipo detectado y extensión declarada
        validarCoherenciaTipoYExtension(tipoDetectado, extensionDeclarada, tipoRecurso);

        UsersEntity usuario = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));

        String prefijoUsuario = generarDirectorioUsuario(usuario);
        validarCuotaAlmacenamiento(prefijoUsuario, archivo.getSize());

        String nombreUnico = UUID.randomUUID() + "." + extensionDeclarada;
        String claveDestino = prefijoUsuario + "/" + tipoRecurso.getDirectorioDestino() + "/" + nombreUnico;
        String tipoContenido = tipoDetectado.getMimeType();

        try {
            PutObjectRequest.Builder peticionBuilder = PutObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(claveDestino)
                    .contentType(tipoContenido);

            if (tipoRecurso.esComprobante()) {
                peticionBuilder.contentDisposition("attachment; filename=\"" + nombreUnico + "\"");
            }

            s3Client.putObject(peticionBuilder.build(),
                    RequestBody.fromInputStream(archivo.getInputStream(), archivo.getSize()));
            log.info("Archivo subido exitosamente a R2 en la clave: {} [MIME: {}]", claveDestino, tipoContenido);
        } catch (IOException excepcionIo) {
            log.error("Error de E/S al leer el contenido del archivo: {}", excepcionIo.getMessage(), excepcionIo);
            throw new BadRequestException(
                    "No fue posible leer el archivo para su almacenamiento: " + excepcionIo.getMessage());
        } catch (S3Exception excepcionS3) {
            String detalleS3 = excepcionS3.awsErrorDetails() != null
                    ? excepcionS3.awsErrorDetails().errorMessage()
                    : excepcionS3.getMessage();
            log.error("Error retornado por Cloudflare R2 al almacenar objeto: {}", detalleS3, excepcionS3);
            throw new BadRequestException("Error en el servicio de almacenamiento Cloudflare R2: " + detalleS3);
        } catch (SdkException excepcionSdk) {
            log.error("Error de comunicación con Cloudflare R2 al almacenar objeto: {}",
                    excepcionSdk.getMessage(), excepcionSdk);
            throw new BadRequestException(
                    "No se pudo conectar con el servicio de almacenamiento Cloudflare R2: " + excepcionSdk.getMessage());
        }

        return construirUrlPublica(claveDestino);
    }

    /**
     * Procesa la subida de un recurso obteniendo siempre la identidad del usuario autenticado
     * desde SecurityHelper, protegiendo contra IDOR (FILE-01).
     *
     * <p><b>Orden de operaciones (C-01, M-25):</b>
     * <ol>
     *   <li>Verificar límite de tasa (rate limiting) y cuota de almacenamiento por usuario.</li>
     *   <li>Validar y subir el nuevo archivo a R2 sin transacción activa de base de datos.</li>
     *   <li>Persistir la nueva URL en BD en una transacción corta ({@code guardarLogoUrlEnTransaccion}).
     *       Si el guardado falla, compensar borrando el archivo recién subido en R2 para prevenir huérfanos.</li>
     *   <li>Solo tras la confirmación del guardado (afterCommit), borrar el archivo anterior fuera de la transacción.</li>
     * </ol>
     */
    public RespuestaSubidaRecurso procesarSubidaRecursoSeguro(MultipartFile archivo, TipoRecurso tipoRecurso,
            UUID eventoId) {
        UUID userId = resolverUserIdAutenticado();

        if (rateLimitingService != null) {
            rateLimitingService.checkAllowed("upload:" + userId, 20);
        }

        UsersEntity usuario = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));

        // Capturar URL anterior ANTES de subir, para borrarla solo si todo fue bien.
        String logoUrlAnterior = usuario.getLogoUrl();

        String urlArchivo = subirArchivoSeguro(archivo, tipoRecurso, userId, eventoId);

        if (tipoRecurso == TipoRecurso.LOGO_EMPRESA || tipoRecurso == TipoRecurso.PERFIL_LOGO) {
            // 1. Persistir el nuevo logo en transacción corta. Si falla, compensar borrando de R2
            try {
                guardarLogoUrlEnTransaccion(userId, urlArchivo);
                log.info("Logo de empresa actualizado para el usuario con ID: {}", userId);
            } catch (Exception ex) {
                log.error("Fallo al persistir logoUrl en BD. Eliminando archivo huérfano recién subido en R2: {}", urlArchivo, ex);
                eliminarArchivoPorUrl(urlArchivo, usuario);
                throw ex;
            }

            // 2. Solo si save fue confirmado (afterCommit), borrar el logo anterior fuera de la tx
            if (logoUrlAnterior != null && !logoUrlAnterior.isBlank()) {
                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            eliminarArchivoPorUrl(logoUrlAnterior, usuario);
                        }
                    });
                } else {
                    eliminarArchivoPorUrl(logoUrlAnterior, usuario);
                }
            }
        }

        String nombreOriginal = archivo.getOriginalFilename() != null ? archivo.getOriginalFilename() : "archivo";

        return new RespuestaSubidaRecurso(
                urlArchivo,
                nombreOriginal,
                tipoRecurso,
                userId,
                "Recurso subido exitosamente");
    }

    /**
     * Sube y asocia el logo de empresa / marca de agua al usuario autenticado.
     */
    public RespuestaSubidaRecurso subirLogoEmpresa(MultipartFile archivo, UUID usuarioIdIgnorado) {
        return procesarSubidaRecursoSeguro(archivo, TipoRecurso.LOGO_EMPRESA, null);
    }

    /**
     * Elimina un archivo de Cloudflare R2 con validación estricta de pertenencia (C-01).
     *
     * <p>El borrado se rechaza si:
     * <ul>
     *   <li>La URL/clave no puede extraerse o no empieza por la URL pública configurada.</li>
     *   <li>La clave resultante no comienza con el prefijo del directorio del propietario.</li>
     *   <li>La clave contiene {@code ..} (path traversal).</li>
     * </ul>
     *
     * @param urlOClave  URL pública o clave interna del objeto a eliminar.
     * @param propietario Entidad del usuario propietario; la clave debe colgar de su directorio.
     */
    public void eliminarArchivoPorUrl(String urlOClave, UUID userId) {
        if (urlOClave == null || urlOClave.isBlank() || userId == null) {
            return;
        }
        UsersEntity propietario = userRepository.findById(userId).orElse(null);
        if (propietario == null) {
            log.warn("Borrado omitido: propietario {} no encontrado para URL '{}'", userId, urlOClave);
            return;
        }
        eliminarArchivoPorUrl(urlOClave, propietario);
    }

    public void eliminarArchivoPorUrl(String urlOClave, UsersEntity propietario) {
        if (urlOClave == null || urlOClave.isBlank()) {
            return;
        }

        // Extraer clave; devuelve null si la URL no empieza por la base pública configurada
        String clave = extraerClaveDeUrl(urlOClave);
        if (clave == null || clave.isBlank()) {
            log.warn("Borrado rechazado: la URL '{}' no pertenece al bucket configurado", urlOClave);
            return;
        }

        // Validar que la clave no contenga path traversal
        if (clave.contains("..")) {
            log.warn("Borrado rechazado: path traversal detectado en clave '{}'", clave);
            return;
        }

        // Validar que la clave cuelga del prefijo del propio usuario (o de su prefijo previo con el mismo shortId)
        if (!perteneceAlPropietario(clave, propietario)) {
            log.warn("Borrado rechazado: clave '{}' fuera del prefijo del usuario {} (prefijo esperado: '{}/')",
                    clave, propietario.getUserId(), generarDirectorioUsuario(propietario));
            return;
        }

        try {
            DeleteObjectRequest peticion = DeleteObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(clave)
                    .build();

            s3Client.deleteObject(peticion);
            log.info("Archivo eliminado de R2: {}", clave);
        } catch (S3Exception excepcionS3) {
            log.warn("No se pudo eliminar el archivo anterior en R2 (clave: {}): {}", clave,
                    excepcionS3.awsErrorDetails().errorMessage());
        }
    }

    /**
     * Detecta el tipo binario real del archivo leyendo sus Magic Bytes iniciales.
     */
    public DetectedFileType detectarTipoPorMagicBytes(MultipartFile archivo) {
        try (InputStream is = archivo.getInputStream()) {
            byte[] header = new byte[12];
            int bytesRead = is.read(header);
            if (bytesRead < 4) {
                throw new BadRequestException("El archivo es demasiado pequeño o está corrupto");
            }

            // PNG: 89 50 4E 47
            if ((header[0] & 0xFF) == 0x89 && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47) {
                return DetectedFileType.PNG;
            }

            // JPEG: FF D8 FF
            if ((header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF) {
                return DetectedFileType.JPEG;
            }

            // PDF: 25 50 44 46 (%PDF)
            if (header[0] == 0x25 && header[1] == 0x50 && header[2] == 0x44 && header[3] == 0x46) {
                return DetectedFileType.PDF;
            }

            // WEBP: RIFF....WEBP (52 49 46 46 .... 57 45 42 50)
            if (bytesRead >= 12 && header[0] == 0x52 && header[1] == 0x49 && header[2] == 0x46 && header[3] == 0x46
                    && header[8] == 0x57 && header[9] == 0x45 && header[10] == 0x42 && header[11] == 0x50) {
                return DetectedFileType.WEBP;
            }

            throw new BadRequestException(
                    "Cabecera binaria inválida. Solo se permiten imágenes PNG, JPEG, WEBP y documentos PDF legítimos.");
        } catch (IOException e) {
            throw new BadRequestException("Error leyendo la cabecera binaria del archivo: " + e.getMessage());
        }
    }

    private void validarCoherenciaTipoYExtension(DetectedFileType detectado, String extension, TipoRecurso tipoRecurso) {
        // Validación de PDF solo permitido para comprobantes o guías
        if (detectado == DetectedFileType.PDF && !tipoRecurso.esComprobante() && tipoRecurso != TipoRecurso.GUIA_PDF) {
            throw new BadRequestException("Los archivos PDF solo están permitidos para comprobantes o documentos de guías");
        }

        // Validación de coincidencia entre extensión declarada y tipo binario
        boolean extensionCoincide = switch (detectado) {
            case PNG -> "png".equals(extension);
            case JPEG -> "jpg".equals(extension) || "jpeg".equals(extension);
            case WEBP -> "webp".equals(extension);
            case PDF -> "pdf".equals(extension);
        };

        if (!extensionCoincide) {
            throw new BadRequestException("La extensión '." + extension
                    + "' no coincide con el formato binario real detectado (" + detectado.name() + ").");
        }
    }

    private UUID resolverUserIdAutenticado() {
        if (securityHelper != null) {
            try {
                CustomUserDetails currentUser = securityHelper.getCurrentUser();
                if (currentUser != null && currentUser.getUserId() != null) {
                    return currentUser.getUserId();
                }
            } catch (Exception e) {
                throw new BadRequestException("Acceso no autenticado: se requiere sesión activa para operar almacenamiento");
            }
        }
        throw new BadRequestException("Acceso no autenticado: se requiere sesión activa para operar almacenamiento");
    }

    private void validarArchivo(MultipartFile archivo, TipoRecurso tipoRecurso) {
        if (archivo == null || archivo.isEmpty()) {
            throw new BadRequestException("El archivo es obligatorio y no puede estar vacío");
        }
        if (tipoRecurso == null) {
            throw new BadRequestException("El tipo de recurso es obligatorio");
        }
    }

    private String sanitizarYValidarExtension(String nombreOriginal, TipoRecurso tipoRecurso) {
        if (nombreOriginal == null || !nombreOriginal.contains(".")) {
            throw new BadRequestException("El archivo debe poseer una extensión válida");
        }

        String extensionBruta = nombreOriginal.substring(nombreOriginal.lastIndexOf(".") + 1);
        String extensionSanitizada = extensionBruta.replaceAll("[^a-zA-Z0-9]", "").toLowerCase();

        if (extensionSanitizada.isBlank()) {
            throw new BadRequestException("Extensión de archivo inválida o no reconocida");
        }

        // Prohibir SVG explícitamente para mitigar XSS almacenado
        if ("svg".equals(extensionSanitizada)) {
            throw new BadRequestException("El formato SVG no está permitido por motivos de seguridad.");
        }

        if (!tipoRecurso.esExtensionPermitida(extensionSanitizada)) {
            throw new BadRequestException("La extensión '." + extensionSanitizada + "' no está permitida para "
                    + tipoRecurso.name() + ". Extensiones admitidas: " + tipoRecurso.getExtensionesPermitidas());
        }

        return extensionSanitizada;
    }

    /**
     * Verifica mediante una solicitud HEAD a R2 si un objeto ya existe en el bucket.
     *
     * @param clave Clave del objeto en R2.
     * @return true si el objeto existe, false si no existe o ante error 404.
     */
    public boolean existeObjeto(String clave) {
        if (s3Client == null || nombreBucket == null || clave == null || clave.isBlank()) {
            return false;
        }
        try {
            HeadObjectRequest peticion = HeadObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(clave)
                    .build();
            s3Client.headObject(peticion);
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            log.warn("Error consultando HEAD para '{}' en R2: {}", clave, e.getMessage());
            return false;
        } catch (Exception e) {
            log.warn("Error inesperado en HEAD para '{}' en R2: {}", clave, e.getMessage());
            return false;
        }
    }

    /**
     * Descarga un objeto almacenado en Cloudflare R2 como arreglo de bytes.
     *
     * @param clave Clave del objeto en R2.
     * @return Bytes del objeto o null si no existe / ocurre un error de lectura.
     */
    public byte[] descargarObjeto(String clave) {
        if (s3Client == null || nombreBucket == null || clave == null || clave.isBlank()) {
            return null;
        }
        try {
            GetObjectRequest peticion = GetObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(clave)
                    .build();
            return s3Client.getObjectAsBytes(peticion).asByteArray();
        } catch (NoSuchKeyException e) {
            log.warn("Objeto no encontrado en R2 para '{}': {}", clave, e.getMessage());
            return null;
        } catch (S3Exception e) {
            log.warn("Error descargando '{}' desde R2 (status {}): {}", clave, e.statusCode(), e.getMessage());
            return null;
        } catch (Exception e) {
            log.warn("Error inesperado descargando '{}' desde R2: {}", clave, e.getMessage());
            return null;
        }
    }

    /**
     * Genera una Presigned URL con expiración temporal para descarga directa desde R2
     * sin que el flujo binario pase por la memoria del servidor Tomcat.
     *
     * @param clave Clave del objeto en R2.
     * @param nombreArchivo Nombre sugerido para el archivo al descargarse.
     * @param duracion Tiempo de vigencia de la firma (ej. 15 minutos).
     * @return URL presignada válida.
     */
    public String generarPresignedDownloadUrl(String clave, String nombreArchivo, Duration duracion) {
        if (s3Presigner == null || nombreBucket == null || clave == null || clave.isBlank()) {
            log.warn("S3Presigner o bucket no configurados. Retornando URL pública como fallback.");
            return construirUrlPublica(clave);
        }
        try {
            String sanitizedFilename = (nombreArchivo != null && !nombreArchivo.isBlank())
                    ? nombreArchivo.replaceAll("[^a-zA-Z0-9._-]", "_")
                    : "descarga.pdf";

            GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(clave)
                    .responseContentDisposition("attachment; filename=\"" + sanitizedFilename + "\"")
                    .build();

            GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                    .signatureDuration(duracion != null ? duracion : Duration.ofMinutes(15))
                    .getObjectRequest(getObjectRequest)
                    .build();

            PresignedGetObjectRequest presigned = s3Presigner.presignGetObject(presignRequest);
            return presigned.url().toString();
        } catch (Exception e) {
            log.error("Error al generar presigned URL para {}: {}", clave, e.getMessage(), e);
            return construirUrlPublica(clave);
        }
    }

    /**
     * Sube un archivo PDF efímero a Cloudflare R2 bajo un prefijo temporal.
     *
     * @param contenidoPdf Bytes del PDF.
     * @param claveDestino Clave en R2 (ej: exports/badges/{eventId}/{hash}.pdf).
     * @return Clave de destino.
     */
    public String subirPdfEfimero(byte[] contenidoPdf, String claveDestino) {
        if (s3Client == null || nombreBucket == null) {
            log.warn("S3Client o Bucket no configurados. No se pudo persistir el PDF en R2.");
            return null;
        }
        try {
            PutObjectRequest peticion = PutObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(claveDestino)
                    .contentType("application/pdf")
                    .contentDisposition("attachment; filename=\"fotochecks.pdf\"")
                    .expires(java.time.Instant.now().plus(Duration.ofHours(24)))
                    .build();

            s3Client.putObject(peticion, RequestBody.fromBytes(contenidoPdf));
            log.info("PDF efímero subido a R2 en la clave: {}", claveDestino);
            return claveDestino;
        } catch (S3Exception excepcionS3) {
            log.error("Error al subir PDF efímero a R2: {}", excepcionS3.awsErrorDetails().errorMessage(), excepcionS3);
            throw new BadRequestException("Error al almacenar el PDF efímero en R2: "
                    + excepcionS3.awsErrorDetails().errorMessage());
        }
    }

    /**
     * Sube un archivo PDF generado internamente (como exportaciones de fotochecks/badges) a R2.
     * Almacenado bajo el prefijo del tenant/evento.
     */
    public String subirPdfGenerado(byte[] contenidoPdf, String claveDestino) {
        if (s3Client == null || nombreBucket == null) {
            log.warn("S3Client o Bucket no configurados. No se pudo persistir el PDF en R2.");
            return null;
        }
        try {
            PutObjectRequest peticion = PutObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(claveDestino)
                    .contentType("application/pdf")
                    .contentDisposition("attachment; filename=\"fotochecks.pdf\"")
                    .build();

            s3Client.putObject(peticion, RequestBody.fromBytes(contenidoPdf));
            log.info("PDF de fotochecks subido a R2 en la clave: {}", claveDestino);
            return construirUrlPublica(claveDestino);
        } catch (S3Exception excepcionS3) {
            log.error("Error al subir PDF a R2: {}", excepcionS3.awsErrorDetails().errorMessage(), excepcionS3);
            throw new BadRequestException("Error al almacenar el PDF en almacenamiento en la nube: "
                    + excepcionS3.awsErrorDetails().errorMessage());
        }
    }

    private String construirUrlPublica(String claveDestino) {
        String base = urlPublicaBase.endsWith("/")
                ? urlPublicaBase.substring(0, urlPublicaBase.length() - 1)
                : urlPublicaBase;

        String clave = claveDestino.startsWith("/")
                ? claveDestino.substring(1)
                : claveDestino;

        return base + "/" + clave;
    }

    /**
     * Extrae la clave interna de R2 a partir de una URL pública.
     *
     * <p><b>C-01:</b> Devuelve {@code null} si {@code url} no empieza por la URL pública
     * configurada en {@code cloudflare.r2.public-url}, impidiendo que un valor arbitrario
     * en BD se use como clave de borrado sobre el bucket compartido.
     *
     * @param url URL pública del objeto en R2.
     * @return clave interna del objeto, o {@code null} si la URL no pertenece al bucket.
     */
    private String extraerClaveDeUrl(String url) {
        String base = urlPublicaBase.endsWith("/")
                ? urlPublicaBase.substring(0, urlPublicaBase.length() - 1)
                : urlPublicaBase;

        if (!url.startsWith(base)) {
            // La URL no pertenece al bucket configurado: rechazar para evitar borrado arbitrario
            return null;
        }

        String resto = url.substring(base.length());
        return resto.startsWith("/") ? resto.substring(1) : resto;
    }

    private boolean perteneceAlPropietario(String clave, UsersEntity propietario) {
        if (clave == null || propietario == null) {
            return false;
        }
        String prefijoActual = generarDirectorioUsuario(propietario) + "/";
        if (clave.startsWith(prefijoActual)) {
            return true;
        }
        if (propietario.getUserId() == null) {
            return false;
        }
        String idStr = propietario.getUserId().toString();
        String shortId = idStr.length() >= 8 ? idStr.substring(0, 8) : idStr;
        int slashIdx = clave.indexOf('/');
        if (slashIdx <= 0) {
            return false;
        }
        String primerSegmento = clave.substring(0, slashIdx);
        return primerSegmento.endsWith("-" + shortId) || primerSegmento.equals("u-" + idStr);
    }

    /**
     * Genera el slug normalizado de directorio para un usuario combinando su nombre, apellido
     * y un sufijo corto derivado de su identificador único (ej: 'jose-perez-8e1b6f04').
     */
    public String generarDirectorioUsuario(UsersEntity usuario) {
        if (usuario == null) {
            return "usuario-desconocido";
        }

        String nombre = usuario.getNombre() != null ? usuario.getNombre().trim() : "";
        String apellidos = usuario.getApellidos() != null ? usuario.getApellidos().trim() : "";
        String nombreCompleto = (nombre + " " + apellidos).trim();

        String slug = Normalizer.normalize(nombreCompleto, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");

        String idStr = usuario.getUserId() != null ? usuario.getUserId().toString() : "";
        String shortId = idStr.length() >= 8 ? idStr.substring(0, 8) : (!idStr.isBlank() ? idStr : "user");

        return slug.isBlank() ? "usuario-" + shortId : slug + "-" + shortId;
    }

    /**
     * Calcula la suma total en bytes de los objetos almacenados bajo el prefijo del usuario en R2.
     */
    public long calcularAlmacenamientoUsadoPorUsuario(String prefijoUsuario) {
        if (s3Client == null || nombreBucket == null || prefijoUsuario == null || prefijoUsuario.isBlank()) {
            return 0L;
        }
        long totalBytes = 0;
        String continuationToken = null;
        try {
            do {
                ListObjectsV2Request.Builder builder = ListObjectsV2Request.builder()
                        .bucket(nombreBucket)
                        .prefix(prefijoUsuario + "/");
                if (continuationToken != null) {
                    builder.continuationToken(continuationToken);
                }
                ListObjectsV2Response respuesta = s3Client.listObjectsV2(builder.build());
                if (respuesta == null || respuesta.contents() == null) {
                    break;
                }
                for (S3Object obj : respuesta.contents()) {
                    if (obj.size() != null) {
                        totalBytes += obj.size();
                    }
                }
                continuationToken = Boolean.TRUE.equals(respuesta.isTruncated()) ? respuesta.nextContinuationToken() : null;
            } while (continuationToken != null);
        } catch (Exception e) {
            log.error("No se pudo verificar la cuota en R2 para el prefijo '{}': {}", prefijoUsuario, e.getMessage(), e);
            throw new BadRequestException("No se pudo verificar la cuota de almacenamiento en este momento; por favor reintente.");
        }
        return totalBytes;
    }

    /**
     * Valida que la subida del nuevo archivo no sobrepase la cuota de almacenamiento permitida por usuario.
     */
    public void validarCuotaAlmacenamiento(String prefijoUsuario, long tamanoArchivoNuevo) {
        long espacioUsado = calcularAlmacenamientoUsadoPorUsuario(prefijoUsuario);
        if (espacioUsado + tamanoArchivoNuevo > cuotaMaximaBytes) {
            long cuotaMb = cuotaMaximaBytes / (1024 * 1024);
            long usadoMb = espacioUsado / (1024 * 1024);
            log.warn("Cuota de almacenamiento excedida para '{}': usado={} MB, intentando subir={} bytes, cuota={} MB",
                    prefijoUsuario, usadoMb, tamanoArchivoNuevo, cuotaMb);
            throw new BadRequestException("Ha superado la cuota máxima de almacenamiento permitida (" + cuotaMb + " MB). Espacio usado: " + usadoMb + " MB.");
        }
    }

    /**
     * Ejecuta la actualización de logoUrl del usuario en una transacción de base de datos corta y aislada.
     */
    public void guardarLogoUrlEnTransaccion(UUID userId, String urlArchivo) {
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> {
                UsersEntity u = userRepository.findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));
                u.setLogoUrl(urlArchivo);
                userRepository.save(u);
            });
        } else {
            UsersEntity u = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));
            u.setLogoUrl(urlArchivo);
            userRepository.save(u);
        }
    }
}
