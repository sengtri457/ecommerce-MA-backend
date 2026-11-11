package com.ma.backend.modules.catalog.specification;

import com.ma.backend.modules.catalog.entity.Product;
import io.micrometer.common.util.StringUtils;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public class ProductSpecification {

    public static Specification<Product> search(String search) {
        return ((root, query, cb) -> {
            if (StringUtils.isEmpty(search)) {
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
        return (root, query, cb) -> {
            return cb.isNull(root.get("deletedAt"));
        };
    }

    public static Specification<Product> hasSizes(List<String> sizes) {
        return (root, query, cb) -> {
          if (sizes == null || sizes.isEmpty()) {
              return null;
          }

          return root.join("variants").get("size").in(sizes);
        };
    }

    public static Specification<Product> minPrice(BigDecimal minPrice) {
        return (root, query, cb) -> {
            if (minPrice == null) {
                return null;
            }

            return cb.greaterThanOrEqualTo(root.get("price"), minPrice);
        };
    }

    public static Specification<Product> maxPrice(BigDecimal maxPrice) {
        return (root, query, cb) -> {
            if (maxPrice == null) return null;

            return cb.lessThanOrEqualTo(root.get("price"), maxPrice);
        };
    }
}
