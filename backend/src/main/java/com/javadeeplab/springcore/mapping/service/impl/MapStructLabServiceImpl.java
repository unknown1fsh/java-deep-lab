package com.javadeeplab.springcore.mapping.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.aop.framework.Advised;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import com.javadeeplab.ecommerce.product.dto.request.CreateProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.PatchProductRequest;
import com.javadeeplab.ecommerce.product.dto.request.UpdateProductRequest;
import com.javadeeplab.ecommerce.product.dto.response.ProductResponse;
import com.javadeeplab.ecommerce.product.entity.Product;
import com.javadeeplab.ecommerce.product.enums.ProductStatus;
import com.javadeeplab.ecommerce.product.mapper.ProductMapper;
import com.javadeeplab.springcore.mapping.dto.MapStructLabResult;
import com.javadeeplab.springcore.mapping.dto.MapStructLabResult.Calculation;
import com.javadeeplab.springcore.mapping.model.MapStructLabExperiment;
import com.javadeeplab.springcore.mapping.service.MapStructLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one MapStruct experiment on the real {@code ProductMapper} bean with fresh transient objects and records two
 * {@code OBSERVED} notes: one on the generated {@code ProductMapperImpl} with the mapping steps in {@code data.mapping},
 * and a final one with the checked facts in {@code data.calculations}.
 */
@Service
public class MapStructLabServiceImpl implements MapStructLabService {

    /** The class MapStruct generates at compile time for {@link ProductMapper}. */
    public static final String GENERATED_CLASS = "com.javadeeplab.ecommerce.product.mapper.ProductMapperImpl";

    /** The generated source packaged by maven-resources-plugin so the Source panel can open it. */
    static final String GENERATED_SOURCE =
            "lab-sources/com/javadeeplab/ecommerce/product/mapper/ProductMapperImpl.java";

    private static final String CLASS_NAME = MapStructLabServiceImpl.class.getName();

    private final ProductMapper mapper;
    private final TraceRecorder recorder;

    public MapStructLabServiceImpl(ProductMapper mapper, TraceRecorder recorder) {
        this.mapper = mapper;
        this.recorder = recorder;
    }

    @Override
    public MapStructLabResult run(MapStructLabExperiment experiment) {
        String slug = experiment.slug();
        Observed observed = switch (experiment) {
            case GENERATED_IMPLEMENTATION -> generatedImplementation();
            case UPDATE_VS_PATCH -> updateVsPatch();
            case IGNORED_TARGETS -> ignoredTargets();
        };
        List<MappingStep> mapping = observed.mapping();
        List<Calculation> calculations = observed.calculations();
        String methodName = methodName(experiment);

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get(
                                "map01." + slug + ".title",
                                observed.titleArguments().toArray()))
                .observationType(ObservationType.OBSERVED)
                .className(GENERATED_CLASS)
                .methodName(observed.mapperMethod())
                .explanation(TraceText.get("map01." + slug + ".explanation"))
                .status(TraceStatus.SUCCESS)
                .data(Map.of(
                        "mapping",
                        mapping.stream().map(MapStructLabServiceImpl::asMap).toList())));

        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("map01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("map01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(MapStructLabServiceImpl::asMap)
                                .toList())));
        return new MapStructLabResult(slug, calculations);
    }

    /** Experiment 1: the bean is the plain generated ProductMapperImpl, no reflection, null checks in its source. */
    private Observed generatedImplementation() {
        ProductMapper bean = generatedImplementation(mapper);
        Class<?> implClass = AopUtils.getTargetClass(bean);
        String simpleName = implClass.getSimpleName();
        boolean aopProxy = AopUtils.isAopProxy(bean);
        boolean implementsProductMapper = ProductMapper.class.isAssignableFrom(implClass);
        String source = generatedSource();
        boolean noReflection = !source.contains("java.lang.reflect");
        boolean hasNullCheck = source.contains("if ( request == null ) {");

        Product product = product(
                "SKU-1",
                "Effective Transactions",
                "original",
                new BigDecimal("349.90"),
                "TRY",
                25,
                ProductStatus.ACTIVE);
        ProductResponse response = bean.toResponse(product);
        List<MappingStep> mapping = List.of(new MappingStep(
                "toResponse(product) called on the generated mapper",
                "toResponse",
                "Product{sku=SKU-1, name=Effective Transactions, status=ACTIVE}",
                "ProductResponse{sku=" + response.sku() + ", name=" + response.name() + ", status=" + response.status()
                        + "}"));
        List<Calculation> calculations = List.of(
                text("generated target class simple name", simpleName, "ProductMapperImpl"),
                bool("AopUtils.isAopProxy(generated target)", aopProxy, false),
                bool("bean class implements ProductMapper", implementsProductMapper, true),
                bool("generated source has no java.lang.reflect", noReflection, true),
                bool("generated source has a null check", hasNullCheck, true));
        return new Observed(mapping, calculations, List.of(simpleName), "toResponse");
    }

    /** Experiment 2: updateEntity writes a null description over the entity; patchEntity keeps the old value. */
    private Observed updateVsPatch() {
        Product updated =
                product("SKU-1", "Original", "original", new BigDecimal("10.00"), "TRY", 5, ProductStatus.DRAFT);
        UpdateProductRequest update = new UpdateProductRequest(
                "Updated", null, new BigDecimal("20.00"), "USD", 7, 1L, ProductStatus.ACTIVE, 0L);
        mapper.updateEntity(update, updated);

        Product patched =
                product("SKU-1", "Original", "original", new BigDecimal("10.00"), "TRY", 5, ProductStatus.DRAFT);
        PatchProductRequest patch = new PatchProductRequest("Patched", null, null, null, null, null, null, 0L);
        mapper.patchEntity(patch, patched);

        List<MappingStep> mapping = List.of(
                new MappingStep(
                        "updateEntity(UpdateProductRequest{description=null}, product)",
                        "updateEntity",
                        "UpdateProductRequest{name=Updated, description=null, status=ACTIVE}",
                        "description=" + textOf(updated.getDescription())),
                new MappingStep(
                        "patchEntity(PatchProductRequest{description=null}, product)",
                        "patchEntity",
                        "PatchProductRequest{name=Patched, description=null}",
                        "description=" + textOf(patched.getDescription())));
        List<Calculation> calculations = List.of(
                text("description after updateEntity", updated.getDescription(), null),
                text("description after patchEntity", patched.getDescription(), "original"));
        return new Observed(
                mapping,
                calculations,
                List.of(textOf(updated.getDescription()), textOf(patched.getDescription())),
                "patchEntity");
    }

    /** Experiment 3: ignored targets keep their value and a null request status defaults to DRAFT. */
    private Observed ignoredTargets() {
        Product product =
                product("SKU-1", "Original", "original", new BigDecimal("10.00"), "TRY", 5, ProductStatus.ACTIVE);
        UpdateProductRequest update = new UpdateProductRequest(
                "Updated", "changed", new BigDecimal("20.00"), "USD", 7, 1L, ProductStatus.DISCONTINUED, 0L);
        mapper.updateEntity(update, product);

        CreateProductRequest create = new CreateProductRequest(
                "SKU-2", "New product", "created", new BigDecimal("30.00"), "TRY", 3, 1L, null);
        Product created = mapper.toEntity(create);

        List<MappingStep> mapping = List.of(
                new MappingStep(
                        "updateEntity(UpdateProductRequest{description=changed}, product)",
                        "updateEntity",
                        "UpdateProductRequest{name=Updated, description=changed, status=DISCONTINUED}",
                        "sku=" + product.getSku()),
                new MappingStep(
                        "toEntity(CreateProductRequest{status=null})",
                        "toEntity",
                        "CreateProductRequest{sku=SKU-2, status=null}",
                        "status=" + created.getStatus() + ", category=" + created.getCategory()));
        List<Calculation> calculations = List.of(
                text("sku after updateEntity", product.getSku(), "SKU-1"),
                text("status after toEntity with null request status", created.getStatus(), ProductStatus.DRAFT),
                text("category after toEntity", created.getCategory(), null));
        return new Observed(mapping, calculations, List.of(product.getSku(), created.getStatus()), "updateEntity");
    }

    /**
     * The generated implementation behind the injected bean. In the running application the bean sits under
     * {@code ..mapper..}, so the layer-tracing aspect wraps it in a Spring proxy; unwrapping the advised target shows
     * the plain generated instance. A direct instance (for example in a unit test) is returned as is.
     */
    static ProductMapper generatedImplementation(ProductMapper bean) {
        if (bean instanceof Advised advised) {
            try {
                Object target = advised.getTargetSource().getTarget();
                if (target instanceof ProductMapper raw) {
                    return raw;
                }
            } catch (Exception ex) {
                throw new IllegalStateException("Cannot unwrap the ProductMapper proxy to its generated instance", ex);
            }
        }
        return bean;
    }

    private static String generatedSource() {
        ClassPathResource resource = new ClassPathResource(GENERATED_SOURCE);
        if (!resource.exists()) {
            throw new IllegalStateException("Generated mapper source is not packaged: " + GENERATED_SOURCE);
        }
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read " + GENERATED_SOURCE, ex);
        }
    }

    private static Product product(
            String sku,
            String name,
            String description,
            BigDecimal price,
            String currency,
            int stockQuantity,
            ProductStatus status) {
        Product product = new Product();
        product.setSku(sku);
        product.setName(name);
        product.setDescription(description);
        product.setPrice(price);
        product.setCurrency(currency);
        product.setStockQuantity(stockQuantity);
        product.setStatus(status);
        return product;
    }

    private static String methodName(MapStructLabExperiment experiment) {
        return switch (experiment) {
            case GENERATED_IMPLEMENTATION -> "generatedImplementation";
            case UPDATE_VS_PATCH -> "updateVsPatch";
            case IGNORED_TARGETS -> "ignoredTargets";
        };
    }

    private static String textOf(Object value) {
        return String.valueOf(value);
    }

    private static Calculation text(String expression, Object value, Object expected) {
        String actual = textOf(value);
        String wanted = textOf(expected);
        return new Calculation(expression, "String", actual, wanted, actual.equals(wanted));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String text = String.valueOf(value);
        return new Calculation(
                expression, "Boolean", text, String.valueOf(expected), text.equals(String.valueOf(expected)));
    }

    private static Map<String, Object> asMap(MappingStep step) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("step", step.step());
        map.put("method", step.method());
        map.put("input", step.input());
        map.put("output", step.output());
        return map;
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }

    private record MappingStep(String step, String method, String input, String output) {}

    private record Observed(
            List<MappingStep> mapping,
            List<Calculation> calculations,
            List<Object> titleArguments,
            String mapperMethod) {}
}
