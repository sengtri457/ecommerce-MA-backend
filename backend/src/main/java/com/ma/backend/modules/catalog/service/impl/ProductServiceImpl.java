package com.ma.backend.modules.catalog.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.StorageException;
import com.ma.backend.common.storage.StorageService;
import com.ma.backend.common.storage.StoredObject;
import com.ma.backend.common.storage.SupabaseProperties;
import com.ma.backend.modules.catalog.dto.request.*;
import com.ma.backend.modules.catalog.dto.response.*;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.entity.Subcategory;
import com.ma.backend.modules.catalog.mapper.ProductImageMapper;
import com.ma.backend.modules.catalog.mapper.ProductMapper;
import com.ma.backend.modules.catalog.mapper.ProductVariantMapper;
import com.ma.backend.modules.catalog.repository.ProductImageRepository;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.catalog.repository.SubcategoryRepository;
import com.ma.backend.modules.catalog.service.ProductService;
import com.ma.backend.modules.catalog.specification.ProductSpecification;
import com.ma.backend.modules.catalog.specification.VariantSpecification;
import com.ma.backend.modules.catalog.util.DisplayOrderUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductVariantRepository productVariantRepository;
    private final SubcategoryRepository subcategoryRepository;

    private final StorageService storageService;
    private final SupabaseProperties supabaseProperties;

    private final ProductMapper productMapper;
    private final ProductImageMapper productImageMapper;
    private final ProductVariantMapper productVariantMapper;
    private final PlatformTransactionManager transactionManager;

    @Override
    @Transactional
    public ProductResponse createProduct(ProductRequest request, List<MultipartFile> images) {

        Subcategory subcategory = subcategoryRepository.findById(request.subcategoryId()).orElseThrow(
                () -> new ResourceNotFoundException("Subcategory not found.")
        );

        Product product = productMapper.toEntity(request);
        product.setSubcategory(subcategory);
        product.setBasePrice(calculateBasePrice(
                request.originalPrice(),
                request.discountPercent())
        );

        product = productRepository.save(product);

        if (request.variants() != null) {
            for (ProductVariantRequest variantRequest : request.variants()) {
                ProductVariant productVariant = productVariantMapper.toEntity(variantRequest);
                product.addVariant(productVariant);
            }
        }

        List<StoredObject> storedObjects = new ArrayList<>();
        try {
            List<ProductImage> productImages = uploadImages(
                    product,
                    images,
                    storedObjects,
                    1
            );

            productImages.forEach(product::addImage);
            product = productRepository.save(product);

            return productMapper.toDetailResponse(product);
        } catch (RuntimeException ex) {
            cleanupUploadFiles(storedObjects);
            throw ex;
        }
    }

    @Override
    @Transactional
    public ProductResponse updateProduct(Integer id, ProductRequest request) {
        Product product = productRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );

        productMapper.updateEntity(request, product);
        product.setBasePrice(calculateBasePrice(
                request.originalPrice(),
                request.discountPercent())
        );

        if (!Objects.equals(
                request.subcategoryId(),
                product.getSubcategory().getId()
        )) {
            Subcategory subcategory = subcategoryRepository.findById(request.subcategoryId()).orElseThrow(
                    () -> new ResourceNotFoundException("Subcategory not found.")
            );
            product.setSubcategory(subcategory);
        }

        product = productRepository.save(product);

        return productMapper.toResponse(product);
    }

    @Override
    @Transactional
    public void updateProductStatus(Integer id, boolean isActive) {
        Product product = productRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );

        product.setIsActive(isActive);
        productRepository.save(product);
    }

    @Override
    @Transactional
    public void deleteProduct(Integer id) {
        Product product = productRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );
        product.setDeletedAt(Instant.now());
        productRepository.save(product);
    }

    @Override
    public ProductResponse getProduct(Integer id, boolean publicAccess) {
        Product product = productRepository.findProductDetail(id).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );

        // Hide inactive products from public callers by returning 404.
        if (publicAccess && !product.getIsActive()) {
            throw new ResourceNotFoundException("Product not found.");
        }

        ProductResponse detail = productMapper.toDetailResponse(product);
        if (!publicAccess) {
            return detail;
        }

        List<ProductVariantResponse> activeVariants = product.getVariants() == null
                ? List.of()
                : product.getVariants().stream()
                        .filter(v -> Boolean.TRUE.equals(v.getIsActive()) && v.getDeletedAt() == null)
                        .map(productVariantMapper::toResponse)
                        .toList();

        return new ProductResponse(
                detail.id(),
                detail.uuidId(),
                detail.title(),
                detail.brand(),
                detail.description(),
                detail.material(),
                detail.care(),
                detail.basePrice(),
                detail.originalPrice(),
                detail.discountPercent(),
                detail.rating(),
                detail.reviewCount(),
                detail.isNew(),
                detail.isFeatured(),
                detail.createdAt(),
                detail.updatedAt(),
                detail.images(),
                activeVariants,
                detail.subcategory()
        );
    }

    @Override
    public Page<ProductResponse> getProducts(
            ProductFilterRequest filter,
            Pageable pageable, boolean publicAccess
    ) {
        Specification<Product> specification = Specification
                .where(ProductSpecification.notDeleted())
                .and(ProductSpecification.search(filter.getSearchTerm()))
                .and(ProductSpecification.hasDepartment(filter.getDepartmentId()))
                .and(ProductSpecification.hasCategory(filter.getCategoryId()))
                .and(ProductSpecification.hasSubcategory(filter.getSubcategoryId()))
                .and(ProductSpecification.isNew(filter.getIsNew()))
                .and(ProductSpecification.isFeatured(filter.getIsFeatured()))
                .and(ProductSpecification.minPrice(filter.getMinPrice()))
                .and(ProductSpecification.maxPrice(filter.getMaxPrice()))
                .and(ProductSpecification.hasVariant(
                        filter.getSizes(),
                        filter.getColors(),
                        Boolean.TRUE.equals(filter.getInStock()),
                        publicAccess
                ));

        if (publicAccess) {
            specification = specification.and(ProductSpecification.isActive(true));
        } else {
            specification = specification.and(ProductSpecification.isActive(filter.getActive()));
        }

        return productRepository.findAll(specification, pageable).map(productMapper::toResponse);
    }

    @Override
    public DepartmentProductResponse getProductsByDepartmentId(UUID departmentId, int limit) {

        Specification<Product> specification = Specification
                .where(ProductSpecification.notDeleted())
                .and(ProductSpecification.hasDepartment(departmentId))
                .and(ProductSpecification.isActive(true));

        Specification<Product> newSpec = specification.and(ProductSpecification.isNew(true));
        Specification<Product> trendingSpec = specification.and(ProductSpecification.isFeatured(true));

        Pageable pageable = PageRequest.of(
                0, limit,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        List<Product> newProducts = productRepository.findAll(newSpec, pageable).getContent();
        List<Product> trendingProducts = productRepository.findAll(trendingSpec, pageable).getContent();

        return new DepartmentProductResponse(
                newProducts.stream().map(productMapper::toResponse).toList(),
                trendingProducts.stream().map(productMapper::toResponse).toList()
        );
    }

    @Override
    public HomePageProductResponse getProductsForHomepage(int limit) {
        Specification<Product> baseSpec = Specification
                .where(ProductSpecification.notDeleted())
                .and(ProductSpecification.isActive(true));
        Specification<Product> exclusiveSpec = baseSpec.and(ProductSpecification.isFeatured(true));

        Pageable pageable = PageRequest.of(
                0, limit,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        List<Product> exclusiveProducts = fillProducts(
                productRepository.findAll(exclusiveSpec, pageable).getContent(),
                limit,
                baseSpec
        );
        List<Product> bestSellingProducts = fillProducts(
                productRepository.findBestSellingProducts(limit),
                limit,
                baseSpec
        );

        return new HomePageProductResponse(
                exclusiveProducts.stream().map(productMapper::toResponse).toList(),
                bestSellingProducts.stream().map(productMapper::toResponse).toList()
        );
    }

    private BigDecimal calculateBasePrice(BigDecimal originalPrice, Integer discountPercent) {
        BigDecimal discount = BigDecimal.valueOf(discountPercent);

        return originalPrice
                .multiply(BigDecimal.valueOf(100).subtract(discount))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private List<Product> fillProducts(
            List<Product> products,
            int limit,
            Specification<Product> specification
    ) {
        List<Product> result = new ArrayList<>(products);

        if (result.size() < limit) {
            Set<Integer> existingIds = result.stream().map(Product::getId).collect(Collectors.toSet());

            Specification<Product> fillSpec = specification;
            if (!existingIds.isEmpty()) {
                fillSpec = fillSpec.and((root, query, cb) ->
                        cb.not(root.get("id").in(existingIds))
                );
            }

            Pageable pageable = PageRequest.of(
                    0, limit - result.size(),
                    Sort.by(Sort.Direction.DESC, "createdAt")
            );

            List<Product> fillProducts = productRepository
                    .findAll(fillSpec, pageable)
                    .getContent();

            result.addAll(fillProducts);
        }
        return result;
    }





    @Override
    @Transactional
    public List<ProductImageResponse> addImages(Integer productId, List<MultipartFile> images) {
        Product product = productRepository.findById(productId).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );

        List<StoredObject> storedObjects = new ArrayList<>();
        try {
            List<ProductImage> productImages = uploadImages(
                    product,
                    images,
                    storedObjects,
                    DisplayOrderUtil.nextOrder(product.getImages(), ProductImage::getDisplayOrder)
            );

            productImages.forEach(product::addImage);

            List<ProductImage> savedProductImages = productImageRepository.saveAll(productImages);

            return savedProductImages.stream().map(productImageMapper::toResponse).toList();
        } catch (RuntimeException ex) {
            cleanupUploadFiles(storedObjects);
            throw ex;
        }
    }

    @Override
    @Transactional
    public void removeImage(UUID id) {
        ProductImage image = productImageRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Product image not found.")
        );
        String objectPath = storageService.extractObjectPath(
                image.getImageUrl()
        );

        storageService.delete(
                supabaseProperties.getProductBucket(),
                objectPath
        );

        productImageRepository.delete(image);

        List<ProductImage> images = productImageRepository
                .findByProductIdOrderByDisplayOrderAsc(
                        image.getProduct().getId()
                );

        DisplayOrderUtil.normalize(images, ProductImage::setDisplayOrder);
    }

    @Override
    @Transactional
    public void reorderProductImages(Integer productId, ReorderRequest request) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Product not found")
                );

        List<ProductImage> images = product.getImages();

        DisplayOrderUtil.reorder(
                images,
                request.orderedIds(),
                ProductImage::getId,
                ProductImage::setDisplayOrder
        );
    }

    @Override
    @Transactional
    public ProductVariantResponse addVariant(Integer productId, ProductVariantRequest request) {
        Product product = getActiveProduct(productId);

        if (productVariantRepository.existsBySku(request.sku())) {
            throw new ConflictException("Variant SKU already exists.");
        }

        if (productVariantRepository.existsByProductIdAndColorNameAndSize(
                productId,
                request.colorName(),
                request.size()
        )) {
            throw new ConflictException("Variant with the same color and size already exists for this product.");
        }

        ProductVariant variant = productVariantMapper.toEntity(request);
        variant.setProduct(product);

        productVariantRepository.save(variant);

        return productVariantMapper.toResponse(variant);
    }

    @Override
    @Transactional
    public ProductVariantResponse updateVariant(UUID id, UpdateProductVariantRequest request) {
        ProductVariant variant = productVariantRepository.findByIdAndDeletedAtIsNull(id).orElseThrow(
                () -> new ResourceNotFoundException("Product variant not found.")
        );

        if (productVariantRepository.existsBySkuAndIdNot(request.sku(), id)) {
            throw new ConflictException("Variant SKU already exists.");
        }

        if (productVariantRepository.existsByProductIdAndColorNameAndSizeAndIdNot(
                variant.getProduct().getId(),
                request.colorName(),
                request.size(),
                id
        )) {
            throw new ConflictException("Variant with the same color and size already exists for this product.");
        }

        getActiveProduct(variant.getProduct().getId());

        productVariantMapper.updateEntity(request, variant);
        ProductVariant updated = productVariantRepository.save(variant);

        return productVariantMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void adjustStock(UUID variantId, StockAdjustmentRequest request) {
        ProductVariant variant = productVariantRepository.findByIdForUpdate(variantId).orElseThrow(
                () -> new ResourceNotFoundException("Product variant not found.")
        );

        getActiveProduct(variant.getProduct().getId());

        int updatedStock = variant.getStockQuantity() + request.quantity();
        if (updatedStock < 0) {
            throw new BadRequestException("Insufficient stock. Resulting stock quantity cannot be negative.");
        }

        variant.setStockQuantity(updatedStock);
        productVariantRepository.save(variant);
    }

    @Override
    @Transactional
    public void removeVariant(UUID id) {
        ProductVariant variant = productVariantRepository.findByIdAndDeletedAtIsNull(id).orElseThrow(
                () -> new ResourceNotFoundException("Product variant not found.")
        );

        getActiveProduct(variant.getProduct().getId());

        variant.setIsActive(false);
        variant.setDeletedAt(Instant.now());
        productVariantRepository.save(variant);
    }

    @Override
    public Page<ProductVariantResponse> getDeletedVariants(String searchTerm, Pageable pageable) {
        Specification<ProductVariant> specification = Specification
                .where(VariantSpecification.hasDeleted())
                .and(VariantSpecification.search(searchTerm));

        return productVariantRepository.findAll(specification, pageable)
                .map(productVariantMapper::toResponse);
    }

    @Override
    @Transactional
    public void restoreVariant(UUID variantId) {
        ProductVariant variant = productVariantRepository
                .findById(variantId).orElseThrow(
                () -> new ResourceNotFoundException("Product variant not found.")
        );

        if (variant.getDeletedAt() == null) {
            throw new ResourceNotFoundException("Product variant not found.");
        }

        getActiveProduct(variant.getProduct().getId());

        variant.setIsActive(true);
        variant.setDeletedAt(null);
        productVariantRepository.save(variant);
    }

    @Override
    @Transactional
    public void hardDeleteVariant(UUID variantId) {
        ProductVariant variant = productVariantRepository
                .findById(variantId).orElseThrow(
                        () -> new ResourceNotFoundException("Product variant not found.")
                );

        if (variant.getDeletedAt() == null) {
            throw new ResourceNotFoundException("Product variant not found.");
        }

        productVariantRepository.delete(variant);
    }

    @Override
    @Transactional
    public DeletedCountResponse clearDeletedVariants() {
        int count = productVariantRepository.deleteAllDeletedVariants();

        return new DeletedCountResponse(count);
    }

    private Product getActiveProduct(Integer productId) {
        Product product = productRepository.findById(productId).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );

        if (product.getDeletedAt() != null) {
            throw new ConflictException("Cannot manage variants of a deleted product.");
        }

        if (!Boolean.TRUE.equals(product.getIsActive())) {
            throw new ConflictException("Cannot manage variants of an inactive product.");
        }

        return product;
    }

    @Override
    public List<String> getAvailableSizes() {
        return productVariantRepository.findAllAvailableSizes();
    }

    @Override
    public List<String> getAvailableColors() {
        return productVariantRepository.findAllAvailableColors();
    }

    @Override
    public Page<AdminDeletedProductResponse> getDeletedProducts(
            AdminDeletedProductFilterRequest filter,
            Pageable pageable
    ) {

        Specification<Product> specification = Specification
                .where(ProductSpecification.hasDeleted())
                .and(ProductSpecification.search(filter.getSearchTerm()))
                .and(ProductSpecification.hasDepartment(filter.getDepartmentId()))
                .and(ProductSpecification.hasCategory(filter.getCategoryId()))
                .and(ProductSpecification.hasSubcategory(filter.getSubcategoryId()))
                .and(ProductSpecification.minPrice(filter.getMinPrice()))
                .and(ProductSpecification.maxPrice(filter.getMaxPrice()))
                .and(ProductSpecification.fromDeletedDate(filter.getDeletedFrom()))
                .and(ProductSpecification.toDeletedDate(filter.getDeletedTo()));

        return productRepository.findAll(specification, pageable).map(productMapper::toDeletedResponse);
    }

    @Override
    @Transactional
    public void restoreProduct(Integer productId) {
        Product product = productRepository.findById(productId).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );

        if (product.getDeletedAt() == null) {
            throw new ResourceNotFoundException("Product not found.");
        }

        product.setDeletedAt(null);
        productRepository.save(product);
    }

    @Override
    @Transactional
    public void hardDeleteProduct(Integer productId) {
        Product product = productRepository.findById(productId).orElseThrow(
                () -> new ResourceNotFoundException("Product not found.")
        );

        if (product.getDeletedAt() == null) {
            throw new ResourceNotFoundException("Product not found.");
        }

        deleteProductPermanently(product);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DeletedCountResponse clearDeletedProducts() {

        int totalDeleted = 0;
        int batchSize = 50;

        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        while (true) {

            Pageable pageable = PageRequest.of(
                    0,
                    batchSize,
                    Sort.by(
                            Sort.Order.desc("deletedAt"),
                            Sort.Order.asc("id")
                    )
            );

            List<Integer> productIds = productRepository
                    .findByDeletedAtIsNotNull(pageable)
                    .getContent()
                    .stream()
                    .map(Product::getId)
                    .toList();

            if (productIds.isEmpty()) {
                break;
            }

            for (Integer productId : productIds) {
                Boolean deleted = transactionTemplate.execute(status -> {
                    Product product = productRepository.findById(productId).orElse(null);
                    if (product == null || product.getDeletedAt() == null) {
                        return false;
                    }
                    deleteProductPermanently(product);
                    return true;
                });

                if (Boolean.TRUE.equals(deleted)) {
                    totalDeleted++;
                }
            }
        }

        return new DeletedCountResponse(totalDeleted);
    }

    private void deleteProductPermanently(Product product) {
        List<String> imageUrls = product.getImages() == null
                ? List.of()
                : product.getImages().stream()
                        .map(ProductImage::getImageUrl)
                        .toList();

        // Delete product and associated database records first so FK constraints fail before storage deletion
        productRepository.delete(product);
        productRepository.flush();

        cleanupProductImages(imageUrls);
    }


    private List<ProductImage> uploadImages(
            Product product,
            List<MultipartFile> images,
            List<StoredObject> uploadedFiles,
            int startDisplayOrder
    ) {
        if (images == null || images.isEmpty()) {
            return List.of();
        }

        List<ProductImage> productImages = new ArrayList<>();

        for (int i = 0; i < images.size(); i++) {
            StoredObject storedObject = storageService.upload(
                    supabaseProperties.getProductBucket(),
                    "products/" + product.getUuidId(),
                    images.get(i)
            );

            uploadedFiles.add(storedObject);

            ProductImage image = new ProductImage();
            image.setImageUrl(storedObject.publicUrl());
            image.setDisplayOrder(startDisplayOrder + i);

            productImages.add(image);
        }

        return productImages;
    }

    private void cleanupUploadFiles(List<StoredObject> uploadedFiles) {
        for (StoredObject storedObject : uploadedFiles) {
            try {
                storageService.delete(
                        supabaseProperties.getProductBucket(),
                        storedObject.path()
                );
            } catch (RuntimeException ex) {
                log.error(
                        "Failed to clean up uploaded file: {}",
                        storedObject.path(),
                        ex
                );
                throw new StorageException("Failed to clean up uploaded file: " + storedObject.path(), ex);
            }
        }
    }

    private void cleanupProductImages(List<String> imageUrls) {

        for (String imageUrl : imageUrls) {
            try {
                String objectPath = storageService.extractObjectPath(
                        imageUrl
                );

                storageService.delete(
                        supabaseProperties.getProductBucket(),
                        objectPath
                );

            } catch (RuntimeException ex) {
                log.error(
                        "Failed to delete product image: {}",
                        imageUrl,
                        ex
                );

                throw new StorageException(
                        "Failed to delete product image: " + imageUrl,
                        ex
                );
            }
        }
    }
}
