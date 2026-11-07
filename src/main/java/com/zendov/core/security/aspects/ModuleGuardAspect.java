package com.zendov.core.security.aspects;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.services.EventModuleCapabilityService;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * Aspecto AOP que intercepta cualquier petición a métodos o clases anotados
 * con @RequiresModule (AUTH-10).
 * Evalúa mediante EventModuleCapabilityService si el módulo está habilitado
 * para el tenant activo, rechazando tenants nulos o public con BadRequestException.
 */
@Slf4j
@Aspect
@Component
public class ModuleGuardAspect {

    private final com.zendov.core.multitenancy.TenantMetadataCacheService tenantMetadataCacheService;
    private final EventModuleCapabilityService moduleCapabilityService;

    @org.springframework.beans.factory.annotation.Autowired
    public ModuleGuardAspect(
            @org.springframework.beans.factory.annotation.Autowired(required = false) com.zendov.core.multitenancy.TenantMetadataCacheService tenantMetadataCacheService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) EventModuleCapabilityService moduleCapabilityService) {
        this.tenantMetadataCacheService = tenantMetadataCacheService;
        this.moduleCapabilityService = moduleCapabilityService;
    }

    public ModuleGuardAspect(EventModuleCapabilityService moduleCapabilityService) {
        this(null, moduleCapabilityService);
    }

    @Before("@annotation(com.zendov.core.security.annotations.RequiresModule) || @within(com.zendov.core.security.annotations.RequiresModule)")
    public void validateModuleAccess(JoinPoint joinPoint) {
        RequiresModule annotation = extractAnnotation(joinPoint);
        if (annotation == null) {
            return;
        }

        String currentTenant = TenantContext.getCurrentTenant();
        if (currentTenant == null || currentTenant.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
            log.warn("[ModuleGuard] Acceso bloqueado en {}: Se requiere un contexto de tenant válido para acceder al módulo '{}'",
                    joinPoint.getSignature().toShortString(), annotation.value());
            throw new BadRequestException("Se requiere un contexto de tenant válido para acceder a este módulo");
        }

        boolean isEnabled;
        if (tenantMetadataCacheService != null) {
            isEnabled = tenantMetadataCacheService.getTenantMetadata(currentTenant)
                    .map(metadata -> metadata.isModuleEnabled(annotation.value()))
                    .orElse(false);
        } else if (moduleCapabilityService != null) {
            isEnabled = moduleCapabilityService.isCurrentTenantModuleEnabled(annotation.value());
        } else {
            isEnabled = false;
        }

        if (!isEnabled) {
            log.warn("[ModuleGuard] Acceso bloqueado en {}: El módulo '{}' está deshabilitado.",
                    joinPoint.getSignature().toShortString(), annotation.value());
            throw new ModuleDisabledException(annotation.value());
        }
    }

    private RequiresModule extractAnnotation(JoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();

        // 1. Buscar primero en la anotación del método
        RequiresModule annotation = method.getAnnotation(RequiresModule.class);
        if (annotation != null) {
            return annotation;
        }

        // 2. Buscar en la anotación de la clase
        return method.getDeclaringClass().getAnnotation(RequiresModule.class);
    }
}
