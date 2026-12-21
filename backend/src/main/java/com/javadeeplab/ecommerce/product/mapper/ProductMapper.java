package com.javadeeplab.ecommerce.product.mapper;

import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

import com.javadeeplab.ecommerce.product.dto.request.CreateProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.PatchProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.UpdateProductRequest;
import com.javadeeplab.ecommerce.product.dto.response.CategorySummary;
import com.javadeeplab.ecommerce.product.dto.response.ProductResponse;
import com.javadeeplab.ecommerce.product.entity.Category;
import com.javadeeplab.ecommerce.product.entity.DynamicProduct;
import com.javadeeplab.ecommerce.product.entity.Product;

/**
 * MapStruct generates {@code ProductMapperImpl} at compile time (target/generated-sources): plain getters/setters,
 * no reflection. {@code unmappedTargetPolicy=ERROR} (pom) turns a forgotten field into a compile error.
 * <p>
 * Identity, version and audit fields have no setters (BaseEntity), so MapStruct cannot write them at all;
 * the category association is resolved by the service.
 */
@Mapper
public interface ProductMapper {

    ProductResponse toResponse(Product product);

    /** Same response for the {@code @DynamicUpdate} mapping of the same table (compare scenario). */
    ProductResponse toResponse(DynamicProduct product);

    CategorySummary toSummary(Category category);

    @Mapping(target = "category", ignore = true)
    @Mapping(target = "status", defaultValue = "DRAFT")
    Product toEntity(CreateProductRequest request);

    @Mapping(target = "sku", ignore = true)
    @Mapping(target = "category", ignore = true)
    void updateEntity(UpdateProductRequest request, @MappingTarget Product product);

    /** Partial update: null request fields leave the entity untouched. */
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "sku", ignore = true)
    @Mapping(target = "category", ignore = true)
    void patchEntity(PatchProductRequest request, @MappingTarget Product product);

    /**
     * Same partial update onto the {@code @DynamicUpdate} mapping, so the compare scenario differs ONLY in the
     * generated SQL — identical mapping semantics, identical request. Distinct name (not an overload) so mocks
     * and call sites stay unambiguous.
     */
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "sku", ignore = true)
    @Mapping(target = "category", ignore = true)
    void patchDynamicEntity(PatchProductRequest request, @MappingTarget DynamicProduct product);
}
