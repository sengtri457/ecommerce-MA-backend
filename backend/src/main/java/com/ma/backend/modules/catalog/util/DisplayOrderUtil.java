package com.ma.backend.modules.catalog.util;

import com.ma.backend.common.exception.BadRequestException;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;

public final class DisplayOrderUtil {

    public static <T, ID> void reorder(
            List<T> items,
            List<ID> orderedIds,
            Function<T, ID> idExtractor,
            BiConsumer<T, Integer> orderSetter
    ) {
        Map<ID, T> itemMap = new HashMap<>();

        for (T item : items) {
            itemMap.put(idExtractor.apply(item), item);
        }

        Set<ID> existingIds = itemMap.keySet();
        Set<ID> requestedIds = new HashSet<>(orderedIds);

        // Check duplicates and missing/invalid IDs.
        if (requestedIds.size() != orderedIds.size()
                || !existingIds.equals(requestedIds)) {
            throw new BadRequestException(
                    "Invalid reorder request. Include every item exactly once."
            );
        }

        // Assign displayOrder starting from 1.
        for (int i = 0; i < orderedIds.size(); i++) {
            T item = itemMap.get(orderedIds.get(i));
            orderSetter.accept(item, i + 1);
        }
    }


    public static <T> int nextOrder(
            List<T> items,
            Function<T, Integer> orderExtractor
    ) {
        return items.stream()
                .map(orderExtractor)
                .filter(Objects::nonNull)
                .max(Integer::compareTo)
                .orElse(0) + 1;
    }

    public static <T> void normalize(
            List<T> items,
            BiConsumer<T, Integer> orderSetter
    ) {
        for (int i = 0; i < items.size(); i++) {
            orderSetter.accept(items.get(i), i + 1);
        }
    }

}
