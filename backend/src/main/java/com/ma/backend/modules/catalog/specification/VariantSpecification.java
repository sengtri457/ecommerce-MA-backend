package com.ma.backend.modules.catalog.specification;

import com.ma.backend.modules.catalog.entity.ProductVariant;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

public class VariantSpecification {

    public static Specification<ProductVariant> search(String search) {
        return (root, query, cb) -> {
            if (!StringUtils.hasText(search)) {
                return null;
            }

            String keyword = "%" + search.trim().toLowerCase() + "%";

            return cb.or(
                    cb.like(cb.lower(root.get("sku")), keyword),
                    cb.like(cb.lower(root.get("size")), keyword),
                    cb.like(cb.lower(root.get("colorName")), keyword)
            );
        };
    }

    public static Specification<ProductVariant> hasDeleted() {
        return (root, query, cb) ->
                cb.isNotNull(root.get("deletedAt"));
    }
}
