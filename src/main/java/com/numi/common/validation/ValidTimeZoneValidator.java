package com.numi.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.ZoneId;
import java.util.Set;

public class ValidTimeZoneValidator implements ConstraintValidator<ValidTimeZone, String> {

    private static final Set<String> AVAILABLE_ZONES = ZoneId.getAvailableZoneIds();

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return AVAILABLE_ZONES.contains(value);
    }
}
