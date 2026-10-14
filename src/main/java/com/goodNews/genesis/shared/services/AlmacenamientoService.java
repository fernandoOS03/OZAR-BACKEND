package com.goodNews.genesis.shared.services;

import java.io.IOException;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.usuarios.entities.UsersEntity;
import com.goodNews.genesis.modulos.usuarios.repositories.UserRepository;
import com.goodNews.genesis.shared.dtos.RespuestaSubidaRecurso;
import com.goodNews.genesis.shared.enums.TipoRecurso;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Servicio centralizado para la gestión de almacenamiento de archivos en Cloudflare R2
 * mediante el cliente S3.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlmacenamientoService {

    private final S3Client s3Client;
    private final UserRepository userRepository;

    @Value("${cloudflare.r2.bucket-name}")
    private String nombreBucket;

    @Value("${cloudflare.r2.public-url}")
    private String urlPublicaBase;

    /**
     * Sube un archivo a Cloudflare R2 de forma genérica según el tipo de recurso indicado.
     * Aplica validaciones defensivas, sanitización de extensión y generación de nombres únicos.
     *
     * @param archivo      Archivo binario enviado en la solicitud.
     * @param tipoRecurso  Categoría del recurso que determina la ruta y extensiones válidas.
     * @return URL pública absoluta del archivo almacenado.
     */
    public String subirArchivo(MultipartFile archivo, TipoRecurso tipoRecurso) {
        validarArchivo(archivo, tipoRecurso);

        String extensionSanitizada = sanitizarYValidarExtension(archivo.getOriginalFilename(), tipoRecurso);
        String nombreUnico = UUID.randomUUID() + "." + extensionSanitizada;
        String claveDestino = tipoRecurso.getDirectorioDestino() + "/" + nombreUnico;
        String tipoContenido = determinarTipoContenido(archivo, extensionSanitizada);

        try {
            PutObjectRequest peticion = PutObjectRequest.builder()
                    .bucket(nombreBucket)
                    .key(claveDestino)
                    .contentType(tipoContenido)
                    .build();

            s3Client.putObject(peticion, RequestBody.fromInputStream(archivo.getInputStream(), archivo.getSize()));
            log.info("Archivo subido exitosamente a R2 en la clave: {}", claveDestino);
        } catch (IOException excepcionIo) {
            log.error("Error de E/S al leer el contenido del archivo: {}", excepcionIo.getMessage(), excepcionIo);
            throw new BadRequestException("No fue posible leer el archivo para su almacenamiento: " + excepcionIo.getMessage());
        } catch (S3Exception excepcionS3) {
            log.error("Error retornado por Cloudflare R2 al almacenar objeto: {}", excepcionS3.awsErrorDetails().errorMessage(), excepcionS3);
            throw new BadRequestException("Error en el servicio de almacenamiento Cloudflare R2: " + excepcionS3.awsErrorDetails().errorMessage());
        }

        return construirUrlPublica(claveDestino);
    }

    /**
     * Procesa la subida de un recurso asociado a un usuario. Si el tipo de recurso es PERFIL_LOGO,
     * actualiza automáticamente el campo logoUrl en la entidad de Usuario.
     *
     * @param archivo      Archivo binario.
     * @param tipoRecurso  Tipo de recurso a almacenar.
     * @param usuarioId    Identificador único del usuario.
     * @return DTO con los detalles del recurso cargado.
     */
    @Transactional
    public RespuestaSubidaRecurso procesarSubidaRecurso(MultipartFile archivo, TipoRecurso tipoRecurso, UUID usuarioId) {
        if (usuarioId == null) {
            throw new BadRequestException("El identificador del usuario es obligatorio");
        }

        UsersEntity usuario = userRepository.findById(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + usuarioId));

        String urlArchivo = subirArchivo(archivo, tipoRecurso);

        if (tipoRecurso == TipoRecurso.LOGO_EMPRESA || tipoRecurso == TipoRecurso.PERFIL_LOGO) {
            // Si el usuario ya tenía un logo previo de empresa, intentamos eliminar el anterior para evitar recursos huérfanos
            if (usuario.getLogoUrl() != null && !usuario.getLogoUrl().isBlank()) {
                eliminarArchivoPorUrl(usuario.getLogoUrl());
            }

            usuario.setLogoUrl(urlArchivo);
            userRepository.save(usuario);
            log.info("Logo de empresa actualizado para el usuario con ID: {}", usuarioId);
        }

        String nombreOriginal = archivo.getOriginalFilename() != null ? archivo.getOriginalFilename() : "archivo";

        return new RespuestaSubidaRecurso(
                urlArchivo,
                nombreOriginal,
                tipoRecurso,
                usuarioId,
                "Recurso subido exitosamente"
        );
    }

    /**
     * Sube y asocia el logo de empresa / marca de agua a un usuario específico.
     *
     * @param archivo   Archivo de imagen del logo.
     * @param usuarioId ID del usuario que administra la empresa en su perfil.
     * @return DTO con la URL y estado de la subida.
     */
    @Transactional
    public RespuestaSubidaRecurso subirLogoEmpresa(MultipartFile archivo, UUID usuarioId) {
        return procesarSubidaRecurso(archivo, TipoRecurso.LOGO_EMPRESA, usuarioId);
    }

    /**
     * Elimina un archivo de Cloudflare R2 dada su URL pública o su clave interna.
     *
     * @param urlOClave URL pública completa o clave del objeto dentro del bucket.
     */
    public void eliminarArchivoPorUrl(String urlOClave) {
        if (urlOClave == null || urlOClave.isBlank()) {
            return;
        }

        String clave = extraerClaveDeUrl(urlOClave);
        if (clave.isBlank()) {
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
            log.warn("No se pudo eliminar el archivo anterior en R2 (clave: {}): {}", clave, excepcionS3.awsErrorDetails().errorMessage());
        }
    }

    /**
     * Valida de manera defensiva que el archivo no sea nulo ni esté vacío.
     */
    private void validarArchivo(MultipartFile archivo, TipoRecurso tipoRecurso) {
        if (archivo == null || archivo.isEmpty()) {
            throw new BadRequestException("El archivo es obligatorio y no puede estar vacío");
        }
        if (tipoRecurso == null) {
            throw new BadRequestException("El tipo de recurso es obligatorio");
        }
    }

    /**
     * Extrae, sanitiza y valida que la extensión pertenezca a la lista de permitidas.
     */
    private String sanitizarYValidarExtension(String nombreOriginal, TipoRecurso tipoRecurso) {
        if (nombreOriginal == null || !nombreOriginal.contains(".")) {
            throw new BadRequestException("El archivo debe poseer una extensión válida");
        }

        String extensionBruta = nombreOriginal.substring(nombreOriginal.lastIndexOf(".") + 1);
        String extensionSanitizada = extensionBruta.replaceAll("[^a-zA-Z0-9]", "").toLowerCase();

        if (extensionSanitizada.isBlank()) {
            throw new BadRequestException("Extensión de archivo inválida o no reconocida");
        }

        if (!tipoRecurso.esExtensionPermitida(extensionSanitizada)) {
            throw new BadRequestException("La extensión '." + extensionSanitizada + "' no está permitida para "
                    + tipoRecurso.name() + ". Extensiones admitidas: " + tipoRecurso.getExtensionesPermitidas());
        }

        return extensionSanitizada;
    }

    /**
     * Determina el tipo de contenido MIME del archivo asegurando un Content-Type adecuado.
     */
    private String determinarTipoContenido(MultipartFile archivo, String extension) {
        String contentType = archivo.getContentType();
        if (contentType != null && !contentType.isBlank() && !contentType.equalsIgnoreCase("application/octet-stream")) {
            return contentType;
        }

        return switch (extension) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "webp" -> "image/webp";
            case "svg" -> "image/svg+xml";
            case "pdf" -> "application/pdf";
            default -> "application/octet-stream";
        };
    }

    /**
     * Construye la URL pública accesible para el recurso almacenado.
     */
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
     * Extrae la clave interna de una URL pública de R2.
     */
    private String extraerClaveDeUrl(String url) {
        String base = urlPublicaBase.endsWith("/")
                ? urlPublicaBase.substring(0, urlPublicaBase.length() - 1)
                : urlPublicaBase;

        if (url.startsWith(base)) {
            String resto = url.substring(base.length());
            return resto.startsWith("/") ? resto.substring(1) : resto;
        }

        return url;
    }
}
