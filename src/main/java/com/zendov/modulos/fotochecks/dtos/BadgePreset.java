package com.zendov.modulos.fotochecks.dtos;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

public enum BadgePreset {
    CR80(5.40, 8.56),
    A6(10.50, 14.80),
    A7(7.40, 10.50),
    TEN_BY_FIFTEEN(10.00, 15.00),
    NINE_BY_TWELVE(9.00, 12.00),
    CUSTOM(null, null);

    private final Double widthCm;
    private final Double heightCm;

    BadgePreset(Double widthCm, Double heightCm) {
        this.widthCm = widthCm;
        this.heightCm = heightCm;
    }

    public Double widthCm() { return widthCm; }
    public Double heightCm() { return heightCm; }

    @JsonCreator
    public static BadgePreset fromJson(String value) {
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "10X15", "TEN_BY_FIFTEEN" -> TEN_BY_FIFTEEN;
            case "9X12", "NINE_BY_TWELVE" -> NINE_BY_TWELVE;
            default -> valueOf(normalized);
        };
    }

    @JsonValue
    public String jsonValue() {
        return switch (this) {
            case TEN_BY_FIFTEEN -> "10X15";
            case NINE_BY_TWELVE -> "9X12";
            default -> name();
        };
    }
}
