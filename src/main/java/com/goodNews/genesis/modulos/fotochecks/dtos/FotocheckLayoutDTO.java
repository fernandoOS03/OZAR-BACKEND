package com.goodNews.genesis.modulos.fotochecks.dtos;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record FotocheckLayoutDTO(
        @Min(1) @Max(8) Integer cardsPerPage,
        @Min(1) Integer columns,
        @Min(1) Integer rows,
        String pageSize
) {
    public FotocheckLayoutDTO {
        cardsPerPage = cardsPerPage == null ? 8 : cardsPerPage;
        columns = columns == null ? 2 : columns;
        rows = rows == null ? 4 : rows;
        pageSize = pageSize == null ? "A4" : pageSize;
    }
}
