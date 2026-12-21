package com.javadeeplab.ecommerce.product.controller;

import java.net.URI;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.ecommerce.product.dto.request.CreateProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.PatchProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.UpdateProductRequest;
import com.javadeeplab.ecommerce.product.dto.response.CategorySummary;
import com.javadeeplab.ecommerce.product.dto.response.ProductResponse;
import com.javadeeplab.ecommerce.product.service.ProductService;
import com.javadeeplab.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * HTTP adapter only: no business rules, no repositories, no entities in signatures (ArchUnit-enforced).
 * Permissions are checked per method with {@code @PreAuthorize}.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Products", description = "Product CRUD Lab — ilk dikey dilim")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @Operation(
            summary = "Ürünleri sayfalı listele",
            description = "Sıralanabilir alanlar: name, price, createdAt, stockQuantity, sku, id. size en fazla 100.")
    @GetMapping("/products")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public PageResponse<ProductResponse> list(
            @Parameter(description = "page, size, sort=field,asc|desc (birden fazla sort tekrar edilebilir)")
                    @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC)
                    Pageable pageable) {
        return productService.findAll(pageable);
    }

    @Operation(summary = "Ürün detayı", description = "ETag header'ı \"v{version}\" formatındadır.")
    @GetMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ResponseEntity<ProductResponse> get(@PathVariable Long id) {
        ProductResponse product = productService.findById(id);
        return ResponseEntity.ok().eTag("v" + product.version()).body(product);
    }

    @Operation(summary = "Ürün oluştur")
    @ApiResponse(responseCode = "201", description = "Oluşturuldu")
    @ApiResponse(
            responseCode = "400",
            description = "Validation hatası",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(hidden = true)))
    @ApiResponse(
            responseCode = "409",
            description = "SKU zaten var (PRODUCT_SKU_ALREADY_EXISTS)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(hidden = true)))
    @PostMapping("/products")
    @PreAuthorize("hasAuthority('PRODUCT_CREATE')")
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody CreateProductRequest request) {
        ProductResponse created = productService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/products/" + created.id()))
                .eTag("v" + created.version())
                .body(created);
    }

    @Operation(
            summary = "Ürünü tamamen güncelle (PUT)",
            description = "Tüm alanlar + okunmuş version zorunlu. Version uyuşmazsa 409 PRODUCT_VERSION_CONFLICT.")
    @PutMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ResponseEntity<ProductResponse> update(
            @PathVariable Long id, @Valid @RequestBody UpdateProductRequest request) {
        ProductResponse updated = productService.update(id, request);
        return ResponseEntity.ok().eTag("v" + updated.version()).body(updated);
    }

    @Operation(
            summary = "Ürünü kısmi güncelle (PATCH, merge-patch semantiği)",
            description = "Sadece gönderilen alanlar değişir. version zorunlu.")
    @PatchMapping(
            path = "/products/{id}",
            consumes = {"application/json", "application/merge-patch+json"})
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ResponseEntity<ProductResponse> patch(
            @PathVariable Long id, @Valid @RequestBody PatchProductRequest request) {
        ProductResponse patched = productService.patch(id, request);
        return ResponseEntity.ok().eTag("v" + patched.version()).body(patched);
    }

    @Operation(
            summary = "Ürünü @DynamicUpdate eşlemesiyle kısmi güncelle (karşılaştırma senaryosu)",
            description = "patch ile aynı istek ve aynı satır; tek fark aynı tabloya map edilen DynamicProduct "
                    + "eşlemesidir. Compare görünümünde UPDATE'in SET bloğunda yalnızca kirli kolonları "
                    + "görürsün: write amplification karşılaştırması (NEW-01).")
    @PatchMapping(
            path = "/products/{id}/dynamic",
            consumes = {"application/json", "application/merge-patch+json"})
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ResponseEntity<ProductResponse> patchDynamic(
            @PathVariable Long id, @Valid @RequestBody PatchProductRequest request) {
        ProductResponse patched = productService.patchWithDynamicUpdate(id, request);
        return ResponseEntity.ok().eTag("v" + patched.version()).body(patched);
    }

    @Operation(summary = "Ürünü sil", description = "PRODUCT_DELETE yetkisi gerekir (manager'da yok → 403).")
    @ApiResponse(responseCode = "204", description = "Silindi")
    @DeleteMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_DELETE')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        productService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Kategoriler")
    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public List<CategorySummary> categories() {
        return productService.findCategories();
    }
}
