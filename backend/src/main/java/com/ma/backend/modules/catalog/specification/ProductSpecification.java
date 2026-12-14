package com.ma.backend.modules.catalog.specification;

import com.ma.backend.modules.catalog.entity.Product;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ProductSpecification {

    public static Specification<Product> search(String search) {
        return ((root, query, cb) -> {
            if (!StringUtils.hasText(search)) {
                return null;
            }

            String keyword = "%" + search.trim().toLowerCase() + "%";

            return cb.or(
                cb.like(cb.lower(root.get("title")), keyword),
                cb.like(cb.lower(root.get("brand")), keyword)
            );
        });
    }

    public static Specification<Product> hasDepartment(UUID departmentId) {
        return (root, query, cb) -> {
          if (departmentId == null) {
              return null;
          }

          return cb.equal(
                  root.get("subcategory").get("category").get("department").get("id"),
                  departmentId
          );
        };
    }

    public static Specification<Product> hasCategory(UUID categoryId) {
        return (root, query, cb) -> {
            if (categoryId == null) {
                return null;
            }

            return cb.equal(root.get("subcategory").get("category").get("id"), categoryId);
        };
    }

    public static Specification<Product> hasSubcategory(UUID subcategoryId) {
        return (root, query, cb) -> {
          if (subcategoryId == null) {
              return null;
          }

          return cb.equal(root.get("subcategory").get("id"), subcategoryId);
        };
    }

    public static Specification<Product> isNew(Boolean isNew) {
        return (root, query, cb) -> {
            if (isNew == null) {
                return null;
            }
            return cb.equal(root.get("isNew"), isNew);
        };
    }

    public static Specification<Product> isFeatured(Boolean isFeatured) {
        return (root, query, cb) -> {
            if (isFeatured == null) {
                return null;
            }
            return cb.equal(root.get("isFeatured"), isFeatured);
        };
    }

    public static Specification<Product> isActive(Boolean isActive) {
        return (root, query, cb) -> {
            if (isActive == null) {
                return null;
            }
            return cb.equal(root.get("isActive"), isActive);
        };
    }

    public static Specification<Product> notDeleted() {
        return (root, query, cb)
                -> cb.isNull(root.get("deletedAt"));
    }

    public static Specification<Product> hasSizes(List<String> sizes) {
        return hasSizes(sizes, false);
    }

    public static Specification<Product> hasSizes(List<String> sizes, boolean activeVariantsOnly) {
        return (root, query, cb) -> {
            if (sizes == null || sizes.isEmpty()) {
                return null;
            }

            query.distinct(true);

            var variants = root.join("variants");
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(variants.get("size").in(sizes));
            predicates.add(cb.isNull(variants.get("deletedAt")));
            if (activeVariantsOnly) {
                predicates.add(cb.isTrue(variants.get("isActive")));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    public static Specification<Product> minPrice(BigDecimal minPrice) {
        return (root, query, cb) -> {
            if (minPrice == null) {
                return null;
            }

            return cb.greaterThanOrEqualTo(root.get("basePrice"), minPrice);
        };
    }

    public static Specification<Product> maxPrice(BigDecimal maxPrice) {
        return (root, query, cb) -> {
            if (maxPrice == null) return null;

            return cb.lessThanOrEqualTo(root.get("basePrice"), maxPrice);
        };
    }

    public static Specification<Product> fromDeletedDate(Instant from) {
        return (root, query, cb) -> {
            if (from == null) {
                return null;
            }

            return cb.greaterThanOrEqualTo(root.get("deletedAt"), from);
        };
    }

    public static Specification<Product> toDeletedDate(Instant to) {
        return (root, query, criteriaBuilder) ->  {
            if (to == null) {
                return null;
            }

            return criteriaBuilder.lessThanOrEqualTo(root.get("deletedAt"), to);
        };
    }

    public static Specification<Product> hasDeleted() {
        return (root, query, cb) ->
             cb.isNotNull(root.get("deletedAt"));
    }
}
