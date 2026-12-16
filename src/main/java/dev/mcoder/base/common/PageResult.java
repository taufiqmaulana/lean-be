package dev.mcoder.base.common;

import io.quarkus.hibernate.orm.panache.PanacheQuery;
import io.quarkus.panache.common.Sort;
import jakarta.ws.rs.BadRequestException;
import java.util.List;
import java.util.Set;

/**
 * One page of a list. Matches the frontend DataTable contract: `nextCursor` is the next
 * page index, or null on the last page.
 */
public record PageResult<T>(List<T> rows, Integer nextCursor, long total) {

    public static final int MAX_SIZE = 1000;

    public static <T> PageResult<T> of(PanacheQuery<T> query, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BadRequestException("page must be >= 0 and size between 1 and " + MAX_SIZE);
        }
        var rows = query.page(page, size).list();
        var total = query.count();
        var hasMore = (long) (page + 1) * size < total;
        return new PageResult<>(rows, hasMore ? page + 1 : null, total);
    }

    /**
     * Parses `name` / `-name` (descending), comma separated; `fallback` when blank. Only
     * `allowed` fields pass, since they end up in the query text.
     */
    public static Sort sort(String sort, String fallback, Set<String> allowed) {
        var requested = sort != null && !sort.isBlank();
        var result = Sort.empty();
        for (var part : (requested ? sort : fallback).split(",")) {
            var desc = part.startsWith("-");
            var field = desc ? part.substring(1) : part;
            if (requested && !allowed.contains(field)) throw new BadRequestException("Cannot sort by " + field);
            result = desc ? result.and(field, Sort.Direction.Descending) : result.and(field);
        }
        return result;
    }
}
