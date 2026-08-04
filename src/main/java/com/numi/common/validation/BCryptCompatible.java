package com.numi.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = BCryptCompatibleValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface BCryptCompatible {

    String message() default "no puede superar los 72 bytes (ojo: acentos y emojis ocupan más de un byte)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
