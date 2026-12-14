package com.ma.backend.modules.catalog.service.impl;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.storage.StorageService;
import com.ma.backend.common.storage.SupabaseProperties;
import com.ma.backend.modules.catalog.dto.request.AdminDeletedProductFilterRequest;
import com.ma.backend.modules.catalog.dto.request.ProductFilterRequest;
import com.ma.backend.modules.catalog.dto.request.ProductVariantRequest;
import com.ma.backend.modules.catalog.dto.request.ReorderRequest;
import com.ma.backend.modules.catalog.dto.response.AdminDeletedProductResponse;
import com.ma.backend.modules.catalog.dto.response.HomePageProductResponse;
import com.ma.backend.modules.catalog.dto.response.ProductResponse;
import com.ma.backend.modules.catalog.dto.response.ProductVariantResponse;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.mapper.ProductImageMapper;
import com.ma.backend.modules.catalog.mapper.ProductMapper;
import com.ma.backend.modules.catalog.mapper.ProductVariantMapper;
import com.ma.backend.modules.catalog.repository.ProductImageRepository;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.catalog.repository.SubcategoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceImplTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;
    @Mock
    private SubcategoryRepository subcategoryRepository;
    @Mock
    private StorageService storageService;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private ProductImageMapper productImageMapper;
    @Mock
    private ProductVariantMapper productVariantMapper;

    private SupabaseProperties supabaseProperties;
    private PlatformTransactionManager transactionManager;
    private ProductServiceImpl productService;

    @BeforeEach
    void setUp() {
        supabaseProperties = new SupabaseProperties();
        supabaseProperties.setProductBucket("catalog-media");

        transactionManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
            }
        };

        productService = new ProductServiceImpl(
                productRepository,
                productImageRepository,
                productVariantRepository,
                subcategoryRepository,
                storageService,
                supabaseProperties,
                productMapper,
                productImageMapper,
                productVariantMapper,
                transactionManager
        );
    }

    @Test
    void transactionalAnnotationsShouldBePresentOnWriteMethods() throws NoSuchMethodException {
        assertReadWriteTransactional(ProductServiceImpl.class.getMethod("reorderProductImages", Integer.class, ReorderRequest.class));
        assertReadWriteTransactional(ProductServiceImpl.class.getMethod("addVariant", Integer.class, ProductVariantRequest.class));
        assertReadWriteTransactional(ProductServiceImpl.class.getMethod("restoreVariant", UUID.class));
        assertReadWriteTransactional(ProductServiceImpl.class.getMethod("hardDeleteVariant", UUID.class));
        assertReadWriteTransactional(ProductServiceImpl.class.getMethod("clearDeletedVariants"));

        Method clearDeletedProducts = ProductServiceImpl.class.getMethod("clearDeletedProducts");
        Transactional tx = clearDeletedProducts.getAnnotation(Transactional.class);
        assertNotNull(tx);
        assertEquals(Propagation.NOT_SUPPORTED, tx.propagation());
    }

    private void assertReadWriteTransactional(Method method) {
        Transactional tx = method.getAnnotation(Transactional.class);
        assertNotNull(tx, () -> method.getName() + " should declare @Transactional");
        assertFalse(tx.readOnly(), () -> method.getName() + " should not be readOnly");
    }

    @Test
    void getDeletedProductsShouldQueryAndMapResultsWithInstantDateFilters() {
        AdminDeletedProductFilterRequest filter = new AdminDeletedProductFilterRequest();
        filter.setSearchTerm("coat");
        filter.setDeletedFrom(Instant.parse("2026-11-01T00:00:00Z"));
        filter.setDeletedTo(Instant.parse("2026-12-01T23:59:59Z"));

        Product deletedProduct = createProduct(10, true, Instant.now());
        AdminDeletedProductResponse mapped = new AdminDeletedProductResponse(
                10,
                deletedProduct.getUuidId(),
                "Cashmere Coat",
                "MA",
                new BigDecimal("200.00"),
                new BigDecimal("250.00"),
                20,
                null,
                "Women",
                "Outerwear",
                "Coats",
                true,
                deletedProduct.getDeletedAt()
        );

        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.findAll(ArgumentMatchers.<Specification<Product>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(deletedProduct), pageable, 1));
        when(productMapper.toDeletedResponse(deletedProduct)).thenReturn(mapped);

        Page<AdminDeletedProductResponse> result = productService.getDeletedProducts(filter, pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals(10, result.getContent().getFirst().id());
    }

    @Test
    void restoreProductShouldClearDeletedAtWhenProductIsDeleted() {
        Product product = createProduct(1, true, Instant.now());
        when(productRepository.findById(1)).thenReturn(Optional.of(product));

        productService.restoreProduct(1);

        assertNull(product.getDeletedAt());
        verify(productRepository).save(product);
    }

    @Test
    void restoreProductShouldThrowWhenProductIsNotDeleted() {
        Product activeProduct = createProduct(1, true, null);
        when(productRepository.findById(1)).thenReturn(Optional.of(activeProduct));

        assertThrows(ResourceNotFoundException.class, () -> productService.restoreProduct(1));
        verify(productRepository, never()).save(any());
    }

    @Test
    void hardDeleteProductShouldThrowWhenProductIsNotDeleted() {
        Product activeProduct = createProduct(1, true, null);
        when(productRepository.findById(1)).thenReturn(Optional.of(activeProduct));

        assertThrows(ResourceNotFoundException.class, () -> productService.hardDeleteProduct(1));
        verify(productRepository, never()).delete(any(Product.class));
        verifyNoInteractions(storageService);
    }

    @Test
    void hardDeleteProductShouldDeleteDatabaseBeforeStorage() {
        Product product = createProduct(1, true, Instant.now());
        ProductImage image = new ProductImage();
        image.setImageUrl("https://example.supabase.co/storage/v1/object/public/catalog-media/products/1/a.png");
        product.addImage(image);

        when(productRepository.findById(1)).thenReturn(Optional.of(product));
        when(storageService.extractObjectPath(image.getImageUrl())).thenReturn("products/1/a.png");

        productService.hardDeleteProduct(1);

        InOrder inOrder = inOrder(productRepository, storageService);
        inOrder.verify(productRepository).delete(product);
        inOrder.verify(productRepository).flush();
        inOrder.verify(storageService).delete("catalog-media", "products/1/a.png");
    }

    @Test
    void hardDeleteProductShouldNotTouchStorageWhenDatabaseDeleteFails() {
        Product product = createProduct(1, true, Instant.now());
        ProductImage image = new ProductImage();
        image.setImageUrl("https://example.supabase.co/storage/v1/object/public/catalog-media/products/1/a.png");
        product.addImage(image);

        when(productRepository.findById(1)).thenReturn(Optional.of(product));
        doThrow(new DataIntegrityViolationException("FK violation")).when(productRepository).flush();

        assertThrows(DataIntegrityViolationException.class, () -> productService.hardDeleteProduct(1));

        verifyNoInteractions(storageService);
    }

    @Test
    void clearDeletedProductsShouldDeleteInBatchesAndReturnTotalCount() {
        Product first = createProduct(1, true, Instant.now());
        ProductImage firstImage = new ProductImage();
        firstImage.setImageUrl("https://example.supabase.co/storage/v1/object/public/catalog-media/products/1/a.png");
        first.addImage(firstImage);

        Product second = createProduct(2, true, Instant.now());
        ProductImage secondImage = new ProductImage();
        secondImage.setImageUrl("https://example.supabase.co/storage/v1/object/public/catalog-media/products/2/b.png");
        second.addImage(secondImage);

        when(productRepository.findByDeletedAtIsNotNull(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first, second)))
                .thenReturn(Page.empty());
        when(productRepository.findById(1)).thenReturn(Optional.of(first));
        when(productRepository.findById(2)).thenReturn(Optional.of(second));
        when(storageService.extractObjectPath(firstImage.getImageUrl())).thenReturn("products/1/a.png");
        when(storageService.extractObjectPath(secondImage.getImageUrl())).thenReturn("products/2/b.png");

        int deletedCount = productService.clearDeletedProducts().getDeletedCount();

        assertEquals(2, deletedCount);
        verify(productRepository).delete(first);
        verify(productRepository).delete(second);
        verify(productRepository, times(2)).flush();
        verify(storageService).delete("catalog-media", "products/1/a.png");
        verify(storageService).delete("catalog-media", "products/2/b.png");
    }

    @Test
    void getDeletedVariantsShouldReturnMappedPage() {
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = createVariant(variantId, createProduct(1, true, null), Instant.now());
        ProductVariantResponse response = new ProductVariantResponse(
                variantId, "SKU-1", "Black", "#000000", "M", 5, null, Instant.now()
        );

        Pageable pageable = PageRequest.of(0, 20);
        when(productVariantRepository.findAll(ArgumentMatchers.<Specification<ProductVariant>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(variant), pageable, 1));
        when(productVariantMapper.toResponse(variant)).thenReturn(response);

        Page<ProductVariantResponse> result = productService.getDeletedVariants("sku", pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals("SKU-1", result.getContent().getFirst().sku());
    }

    @Test
    void restoreVariantShouldRestoreDeletedVariantWhenParentProductIsActive() {
        Product activeProduct = createProduct(1, true, null);
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = createVariant(variantId, activeProduct, Instant.now());
        variant.setIsActive(false);

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(variant));
        when(productRepository.findById(1)).thenReturn(Optional.of(activeProduct));

        productService.restoreVariant(variantId);

        assertNull(variant.getDeletedAt());
        assertTrue(variant.getIsActive());
        verify(productVariantRepository).save(variant);
    }

    @Test
    void restoreVariantShouldRejectSoftDeletedParentProductEvenWhenIsActiveTrue() {
        Product deletedProduct = createProduct(1, true, Instant.now());
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = createVariant(variantId, deletedProduct, Instant.now());

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(variant));
        when(productRepository.findById(1)).thenReturn(Optional.of(deletedProduct));

        assertThrows(ConflictException.class, () -> productService.restoreVariant(variantId));
        verify(productVariantRepository, never()).save(any());
    }

    @Test
    void restoreVariantShouldRejectInactiveParentProduct() {
        Product inactiveProduct = createProduct(1, false, null);
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = createVariant(variantId, inactiveProduct, Instant.now());

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(variant));
        when(productRepository.findById(1)).thenReturn(Optional.of(inactiveProduct));

        assertThrows(ConflictException.class, () -> productService.restoreVariant(variantId));
        verify(productVariantRepository, never()).save(any());
    }

    @Test
    void hardDeleteVariantShouldDeleteOnlyWhenSoftDeleted() {
        UUID variantId = UUID.randomUUID();
        ProductVariant deletedVariant = createVariant(variantId, createProduct(1, true, null), Instant.now());
        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(deletedVariant));

        productService.hardDeleteVariant(variantId);

        verify(productVariantRepository).delete(deletedVariant);
    }

    @Test
    void hardDeleteVariantShouldThrowWhenNotSoftDeleted() {
        UUID variantId = UUID.randomUUID();
        ProductVariant activeVariant = createVariant(variantId, createProduct(1, true, null), null);
        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(activeVariant));

        assertThrows(ResourceNotFoundException.class, () -> productService.hardDeleteVariant(variantId));
        verify(productVariantRepository, never()).delete(any(ProductVariant.class));
    }

    @Test
    void clearDeletedVariantsShouldDelegateToRepository() {
        when(productVariantRepository.deleteAllDeletedVariants()).thenReturn(4);

        int count = productService.clearDeletedVariants().getDeletedCount();

        assertEquals(4, count);
        verify(productVariantRepository).deleteAllDeletedVariants();
    }

    @Test
    void addVariantShouldRejectDuplicateSku() {
        Product activeProduct = createProduct(1, true, null);
        ProductVariantRequest request = new ProductVariantRequest(
                "SKU-DUP", "Black", "#000000", "M", 10, null
        );
        when(productRepository.findById(1)).thenReturn(Optional.of(activeProduct));
        when(productVariantRepository.existsBySku("SKU-DUP")).thenReturn(true);

        assertThrows(ConflictException.class, () -> productService.addVariant(1, request));
        verify(productVariantRepository, never()).save(any());
    }

    @Test
    void addVariantShouldRejectDuplicateColorAndSize() {
        Product activeProduct = createProduct(1, true, null);
        ProductVariantRequest request = new ProductVariantRequest(
                "SKU-NEW", "Black", "#000000", "M", 10, null
        );
        when(productRepository.findById(1)).thenReturn(Optional.of(activeProduct));
        when(productVariantRepository.existsBySku("SKU-NEW")).thenReturn(false);
        when(productVariantRepository.existsByProductIdAndColorNameAndSize(1, "Black", "M")).thenReturn(true);

        assertThrows(ConflictException.class, () -> productService.addVariant(1, request));
        verify(productVariantRepository, never()).save(any());
    }

    @Test
    void reorderProductImagesShouldUpdateDisplayOrderStartingAtOne() {
        Product product = createProduct(1, true, null);
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        ProductImage img1 = new ProductImage();
        img1.setId(id1);
        img1.setDisplayOrder(1);

        ProductImage img2 = new ProductImage();
        img2.setId(id2);
        img2.setDisplayOrder(2);

        product.addImage(img1);
        product.addImage(img2);

        when(productRepository.findById(1)).thenReturn(Optional.of(product));

        productService.reorderProductImages(1, new ReorderRequest(List.of(id2, id1)));

        assertEquals(2, img1.getDisplayOrder());
        assertEquals(1, img2.getDisplayOrder());
    }

    @Test
    void productFilterRequestDefaultsIsNewToNullForFullCatalogBrowsing() {
        ProductFilterRequest filter = new ProductFilterRequest();
        assertNull(filter.getIsNew());
    }

    @Test
    void getProductFiltersInactiveVariantsForPublicAccessButPreservesThemForAdmin() {
        Product product = createProduct(1, true, null);
        product.setUuidId(UUID.randomUUID());
        ProductVariant activeVariant = createVariant(UUID.randomUUID(), product, null);
        activeVariant.setIsActive(true);
        ProductVariant inactiveVariant = createVariant(UUID.randomUUID(), product, null);
        inactiveVariant.setSku("SKU-INACTIVE");
        inactiveVariant.setIsActive(false);
        product.addVariant(activeVariant);
        product.addVariant(inactiveVariant);

        ProductVariantResponse activeResponse = new ProductVariantResponse(
                activeVariant.getId(), "SKU-1", "Black", "#000000", "M", 5, null, Instant.now()
        );
        ProductVariantResponse inactiveResponse = new ProductVariantResponse(
                inactiveVariant.getId(), "SKU-INACTIVE", "Black", "#000000", "XL", 5, null, Instant.now()
        );
        ProductResponse detailResponse = new ProductResponse(
                1, product.getUuidId(), "Coat", "MA", null, null, null,
                new BigDecimal("100.00"), new BigDecimal("120.00"), 17,
                new BigDecimal("5.0"), 0, false, false,
                Instant.now(), Instant.now(), List.of(),
                List.of(activeResponse, inactiveResponse), null
        );

        when(productRepository.findProductDetail(1)).thenReturn(Optional.of(product));
        when(productMapper.toDetailResponse(product)).thenReturn(detailResponse);
        when(productVariantMapper.toResponse(activeVariant)).thenReturn(activeResponse);

        ProductResponse publicResult = productService.getProduct(1, true);
        assertEquals(1, publicResult.variants().size());
        assertEquals("SKU-1", publicResult.variants().getFirst().sku());

        ProductResponse adminResult = productService.getProduct(1, false);
        assertEquals(2, adminResult.variants().size());
    }

    @Test
    void homepageExclusiveProductsFallBackToActiveCatalogWhenFeaturedAreScarce() {
        Product featured = createProduct(1, true, null);
        featured.setIsFeatured(true);
        Product nonFeatured = createProduct(2, true, null);
        nonFeatured.setIsFeatured(false);

        when(productRepository.findAll(ArgumentMatchers.<Specification<Product>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(featured)))
                .thenReturn(new PageImpl<>(List.of(nonFeatured)))
                .thenReturn(new PageImpl<>(List.of(featured)));
        when(productRepository.findBestSellingProducts(2)).thenReturn(List.of());
        when(productMapper.toResponse(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            return new ProductResponse(
                    p.getId(), p.getUuidId(), "Product " + p.getId(), "MA", null, null, null,
                    new BigDecimal("50.00"), new BigDecimal("50.00"), 0,
                    new BigDecimal("5.0"), 0, false, Boolean.TRUE.equals(p.getIsFeatured()),
                    Instant.now(), Instant.now(), List.of(), null, null
            );
        });

        HomePageProductResponse response = productService.getProductsForHomepage(2);

        assertEquals(2, response.exclusiveProducts().size());
        assertEquals(1, response.exclusiveProducts().get(0).id());
        assertEquals(2, response.exclusiveProducts().get(1).id());
    }

    private Product createProduct(Integer id, boolean isActive, Instant deletedAt) {
        Product product = new Product();
        product.setId(id);
        product.setUuidId(UUID.randomUUID());
        product.setIsActive(isActive);
        product.setDeletedAt(deletedAt);
        return product;
    }

    private ProductVariant createVariant(UUID id, Product product, Instant deletedAt) {
        ProductVariant variant = new ProductVariant();
        variant.setId(id);
        variant.setProduct(product);
        variant.setSku("SKU-1");
        variant.setColorName("Black");
        variant.setColorHex("#000000");
        variant.setSize("M");
        variant.setStockQuantity(5);
        variant.setDeletedAt(deletedAt);
        return variant;
    }
}
