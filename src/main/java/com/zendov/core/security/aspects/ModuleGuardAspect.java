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
import java.lang.reflect.Parameter;
import java.util.Objects;
import java.util.UUID;

import org.springframework.web.bind.annotation.PathVariable;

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
        boolean isEnabled;
        if (currentTenant == null || currentTenant.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
            UUID eventoId = extractEventoIdFromPathVariable(joinPoint);
            if (eventoId == null) {
                log.warn("[ModuleGuard] Acceso bloqueado en {}: Se requiere un contexto de tenant válido para acceder al módulo '{}'",
                        joinPoint.getSignature().toShortString(), annotation.value());
                throw new BadRequestException("Se requiere un contexto de tenant válido para acceder a este módulo");
            }
            isEnabled = moduleCapabilityService.isModuleEnabled(eventoId, annotation.value());
        } else {
            isEnabled = moduleCapabilityService.isCurrentTenantModuleEnabled(annotation.value());
        }

        if (!isEnabled) {
            log.warn("[ModuleGuard] Acceso bloqueado en {}: El módulo '{}' está deshabilitado.",
                    joinPoint.getSignature().toShortString(), annotation.value());
            throw new ModuleDisabledException(annotation.value());
        }
    }

    private UUID extractEventoIdFromPathVariable(JoinPoint joinPoint) {
        if (!(joinPoint.getSignature() instanceof MethodSignature signature)) {
            return null;
        }
        Method method = signature.getMethod();
        Parameter[] parameters = method.getParameters();
        Object[] args = joinPoint.getArgs();
        if (parameters == null || args == null) {
            return null;
        }
        int len = Math.min(parameters.length, args.length);
        for (int i = 0; i < len; i++) {
            if (!(args[i] instanceof UUID uuidArg)) {
                continue;
            }
            PathVariable pathVariable = parameters[i].getAnnotation(PathVariable.class);
            if (pathVariable == null) {
                continue;
            }
            String explicitName = !pathVariable.name().isBlank() ? pathVariable.name() : pathVariable.value();
            String resolvedName = !explicitName.isBlank() ? explicitName : parameters[i].getName();
            if ("eventoId".equals(resolvedName) || "eventId".equals(resolvedName)) {
                return uuidArg;
            }
        }
        return null;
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
