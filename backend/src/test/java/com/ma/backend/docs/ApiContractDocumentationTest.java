package com.ma.backend.docs;

import com.ma.backend.modules.address.controller.UserAddressController;
import com.ma.backend.modules.cart.controller.CartController;
import com.ma.backend.modules.catalog.controller.admin.AdminCatalogController;
import com.ma.backend.modules.catalog.controller.admin.AdminProductController;
import com.ma.backend.modules.catalog.controller.publicapi.PublicCatalogController;
import com.ma.backend.modules.catalog.controller.publicapi.PublicTaxonomyController;
import com.ma.backend.modules.cms.controller.AdminBannerController;
import com.ma.backend.modules.cms.controller.AdminStoreSettingsController;
import com.ma.backend.modules.cms.controller.PublicStorefrontController;
import com.ma.backend.modules.order.controller.AdminDashboardController;
import com.ma.backend.modules.order.controller.AdminOrderController;
import com.ma.backend.modules.order.controller.CheckoutController;
import com.ma.backend.modules.order.controller.CustomerOrderController;
import com.ma.backend.modules.payment.controller.AdminPaymentController;
import com.ma.backend.modules.payment.controller.AdminRefundController;
import com.ma.backend.modules.payment.controller.CustomerRefundController;
import com.ma.backend.modules.payment.controller.PaymentController;
import com.ma.backend.modules.promotion.controller.AdminPromotionController;
import com.ma.backend.modules.promotion.controller.PromotionController;
import com.ma.backend.modules.recommendation.controller.RecommendationController;
import com.ma.backend.modules.review.controller.AdminReviewController;
import com.ma.backend.modules.review.controller.CustomerReviewController;
import com.ma.backend.modules.review.controller.PublicReviewController;
import com.ma.backend.modules.user.controller.AdminUserController;
import com.ma.backend.modules.user.controller.UserProfileController;
import com.ma.backend.modules.wishlist.controller.WishlistController;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiContractDocumentationTest {

    private static final List<Class<?>> CONTROLLERS = List.of(
            PublicTaxonomyController.class,
            PublicCatalogController.class,
            UserProfileController.class,
            UserAddressController.class,
            CartController.class,
            CheckoutController.class,
            CustomerOrderController.class,
            AdminOrderController.class,
            AdminDashboardController.class,
            PaymentController.class,
            AdminPaymentController.class,
            CustomerRefundController.class,
            AdminRefundController.class,
            AdminUserController.class,
            AdminCatalogController.class,
            AdminProductController.class,
            WishlistController.class,
            PublicReviewController.class,
            CustomerReviewController.class,
            AdminReviewController.class,
            AdminPromotionController.class,
            PromotionController.class,
            PublicStorefrontController.class,
            AdminBannerController.class,
            AdminStoreSettingsController.class,
            RecommendationController.class
    );

    private static final Pattern IMPLEMENTED_ROW_PATTERN = Pattern.compile(
            "\\|\\s*`(GET|POST|PUT|PATCH|DELETE)`\\s*\\|\\s*`([^`]+)`\\s*\\|[^\\n]*\\|\\s*Implemented\\s*\\|"
    );

    @Test
    void documentedImplementedEndpointsMatchRealControllersExactly() throws IOException {
        Path contractPath = resolveDocPath("docs/API_CONTRACT_AND_DATABASE_SCHEMA.md");
        String content = Files.readString(contractPath, StandardCharsets.UTF_8);

        int plannedIndex = content.indexOf("## 3. Planned Endpoints");
        assertTrue(plannedIndex > 0, "Contract must separate Implemented and Planned endpoints");
        String implementedSection = content.substring(0, plannedIndex);
        String plannedSection = content.substring(plannedIndex);

        Set<String> controllerEndpoints = extractControllerEndpoints();
        Set<String> documentedEndpoints = extractDocumentedImplementedEndpoints(implementedSection);

        for (String endpoint : controllerEndpoints) {
            assertTrue(
                    documentedEndpoints.contains(endpoint),
                    "Implemented controller endpoint is missing from API contract: " + endpoint
            );
        }

        for (String documented : documentedEndpoints) {
            assertTrue(
                    controllerEndpoints.contains(documented),
                    "Documented 'Implemented' endpoint does not exist in controllers: " + documented
            );
        }

        assertEquals(controllerEndpoints.size(), documentedEndpoints.size());
        assertTrue(content.contains("SuccessResponse<T>"));
        assertTrue(content.contains("PaginationResponse<T>"));
        assertTrue(content.contains("ErrorResponse"));
        assertTrue(plannedSection.contains("| Planned |"));
    }

    private Set<String> extractControllerEndpoints() {
        Set<String> endpoints = new LinkedHashSet<>();
        for (Class<?> controller : CONTROLLERS) {
            RequestMapping classMapping = controller.getAnnotation(RequestMapping.class);
            String base = (classMapping != null && classMapping.value().length > 0)
                    ? classMapping.value()[0]
                    : "";

            for (Method method : controller.getDeclaredMethods()) {
                addIfAnnotated(endpoints, base, method.getAnnotation(GetMapping.class), "GET");
                addIfAnnotated(endpoints, base, method.getAnnotation(PostMapping.class), "POST");
                addIfAnnotated(endpoints, base, method.getAnnotation(PutMapping.class), "PUT");
                addIfAnnotated(endpoints, base, method.getAnnotation(PatchMapping.class), "PATCH");
                addIfAnnotated(endpoints, base, method.getAnnotation(DeleteMapping.class), "DELETE");
            }
        }
        return endpoints;
    }

    private void addIfAnnotated(Set<String> endpoints, String base, Object annotation, String httpMethod) {
        if (annotation == null) {
            return;
        }
        String[] paths = switch (annotation) {
            case GetMapping g -> g.value();
            case PostMapping p -> p.value();
            case PutMapping p -> p.value();
            case PatchMapping p -> p.value();
            case DeleteMapping d -> d.value();
            default -> new String[0];
        };
        if (paths.length == 0) {
            endpoints.add(httpMethod + " " + normalizePath(base));
            return;
        }
        for (String sub : paths) {
            endpoints.add(httpMethod + " " + normalizePath(base + sub));
        }
    }

    private Set<String> extractDocumentedImplementedEndpoints(String implementedSection) {
        Set<String> documented = new LinkedHashSet<>();
        Matcher matcher = IMPLEMENTED_ROW_PATTERN.matcher(implementedSection);
        while (matcher.find()) {
            documented.add(matcher.group(1) + " " + normalizePath(matcher.group(2)));
        }
        return documented;
    }

    private String normalizePath(String path) {
        return path.replaceAll("/+$", "");
    }

    private Path resolveDocPath(String relative) {
        Path direct = Path.of(relative);
        if (Files.exists(direct)) {
            return direct;
        }
        Path parent = Path.of("..").resolve(relative);
        if (Files.exists(parent)) {
            return parent;
        }
        throw new IllegalStateException("Could not locate " + relative);
    }
}
