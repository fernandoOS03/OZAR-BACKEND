package com.goodNews.genesis.core.security.annotations;

import com.goodNews.genesis.shared.enums.ModuloEnum;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Anotación para declarar qué módulo se requiere activo para acceder a un Controller o método REST/Servicio.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresModule {
    ModuloEnum value();
}
