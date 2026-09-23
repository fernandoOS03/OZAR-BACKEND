package com.goodNews.genesis.core.security.aspects;

import com.goodNews.genesis.core.exceptions.ModuleDisabledException;
import com.goodNews.genesis.core.security.annotations.RequiresModule;
import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * Aspecto AOP que intercepta cualquier petición a métodos o clases anotados con @RequiresModule.
 * Evalúa mediante EventModuleCapabilityService si el módulo está habilitado para el tenant activo.
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class ModuleGuardAspect {

    private final EventModuleCapabilityService moduleCapabilityService;

    @Before("@annotation(com.goodNews.genesis.core.security.annotations.RequiresModule) || @within(com.goodNews.genesis.core.security.annotations.RequiresModule)")
    public void validateModuleAccess(JoinPoint joinPoint) {
        RequiresModule annotation = extractAnnotation(joinPoint);
        if (annotation == null) {
            return;
        }

        if (!moduleCapabilityService.isCurrentTenantModuleEnabled(annotation.value())) {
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
