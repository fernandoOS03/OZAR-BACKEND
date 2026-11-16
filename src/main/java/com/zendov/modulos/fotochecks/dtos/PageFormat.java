package com.zendov.modulos.fotochecks.dtos;

public enum PageFormat {
    A4(21.0, 29.7),
    A3(29.7, 42.0),
    LETTER(21.59, 27.94),
    LEGAL(21.59, 35.56),
    TABLOID(27.94, 43.18),
    EXACT_SIZE(null, null);

    private final Double widthCm;
    private final Double heightCm;

    PageFormat(Double widthCm, Double heightCm) {
        this.widthCm = widthCm;
        this.heightCm = heightCm;
    }

    public Double widthCm() { return widthCm; }
    public Double heightCm() { return heightCm; }
}
