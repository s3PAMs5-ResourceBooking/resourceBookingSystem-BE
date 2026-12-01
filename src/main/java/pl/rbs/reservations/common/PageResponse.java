package pl.rbs.reservations.common;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/**
 * Stabilny kontrakt JSON dla list stronicowanych (zamiast serializacji {@code PageImpl}).
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(page.getContent().stream().map(mapper).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    /**
     * Stronicowanie listy już przefiltrowanej w pamięci.
     */
    public static <T> PageResponse<T> of(List<T> all, int page, int size) {
        int safeSize = Math.max(size, 1);
        int from = Math.min(Math.max(page, 0) * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        int totalPages = (int) Math.ceil((double) all.size() / safeSize);
        return new PageResponse<>(List.copyOf(all.subList(from, to)), page, safeSize, all.size(), totalPages);
    }
}
