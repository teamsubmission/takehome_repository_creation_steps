package com.claimflow.shared.application;

/** Offset pagination request. Size is capped so no caller can ask for an unbounded page. */
public record PageQuery(int page, int size, String sortField, boolean ascending) {

    public static final int MAX_SIZE = 100;

    public PageQuery {
        if (page < 0) {
            throw new InvalidRequestException("page", "page must be >= 0");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidRequestException("size", "size must be between 1 and " + MAX_SIZE);
        }
    }

    /** Parses {@code field[,asc|desc]}; descending by default. */
    public static PageQuery of(int page, int size, String sort, String defaultField) {
        if (sort == null || sort.isBlank()) {
            return new PageQuery(page, size, defaultField, false);
        }
        String[] parts = sort.split(",", 2);
        boolean ascending = parts.length == 2 && "asc".equalsIgnoreCase(parts[1]);
        return new PageQuery(page, size, parts[0], ascending);
    }
}
