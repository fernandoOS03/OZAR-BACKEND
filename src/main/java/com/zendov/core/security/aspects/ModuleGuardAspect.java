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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Objects;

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

    private final EventModuleCapabilityService moduleCapabilityService;

    @Autowired
    public ModuleGuardAspect(EventModuleCapabilityService moduleCapabilityService) {
        this.moduleCapabilityService = Objects.requireNonNull(moduleCapabilityService, "moduleCapabilityService no puede ser null");
    }

    public ModuleGuardAspect(
            com.zendov.core.multitenancy.TenantMetadataCacheService tenantMetadataCacheService,
            EventModuleCapabilityService moduleCapabilityService) {
        this(moduleCapabilityService);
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

        boolean isEnabled = moduleCapabilityService.isCurrentTenantModuleEnabled(annotation.value());

        if (!isEnabled) {
            log.warn("[ModuleGuard] Acceso bloqueado en {}: El módulo '{}' está deshabilitado.",
                    joinPoint.getSignature().toShortString(), annotation.value());
            throw new ModuleDisabledException(annotation.value());
        }
    }

    private RequiresModule extractAnnotation(JoinPoint joinPoint) {
        if (joinPoint.getSignature() instanceof MethodSignature signature) {
            Method method = signature.getMethod();
            RequiresModule methodAnnotation = method.getAnnotation(RequiresModule.class);
            if (methodAnnotation != null) {
                return methodAnnotation;
            }
            return method.getDeclaringClass().getAnnotation(RequiresModule.class);
        }
        return joinPoint.getTarget() != null ? joinPoint.getTarget().getClass().getAnnotation(RequiresModule.class) : null;
    }
}
