package com.neversolvetwice.common.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PaginationUtils {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 50;

    public static final Sort CREATED_AT_DESC_ID_DESC = Sort.by(
            Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    private PaginationUtils() {
    }

    public static Pageable createPageable(int page, int size) {
        return createPageable(page, size, Sort.unsorted());
    }

    public static Pageable createPageable(int page, int size, Sort sort) {
        if (page < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must not be negative.");
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and " + MAX_PAGE_SIZE + ".");
        }

        return PageRequest.of(page, size, sort);
    }
}
