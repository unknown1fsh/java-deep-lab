package com.javadeeplab.ecommerce.product.lab;

import java.sql.Connection;

import javax.sql.DataSource;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.javadeeplab.ecommerce.product.repository.ProductRepository;
import com.javadeeplab.laboratory.spi.LaboratoryResetHandler;

/**
 * Owns the Product CRUD Lab data. The same seed script runs on first start (empty table) and on every reset.
 * DataSourceUtils returns the connection bound to the current JPA transaction, so the reset is atomic.
 */
@Component
public class ProductCrudLabResetHandler implements LaboratoryResetHandler, ApplicationRunner {

    public static final String LABORATORY_ID = "product-crud";
    private static final ClassPathResource SEED = new ClassPathResource("laboratories/seed/product-crud-lab.sql");

    private final DataSource dataSource;
    private final ProductRepository productRepository;
    private final TransactionTemplate transactionTemplate;

    public ProductCrudLabResetHandler(DataSource dataSource, ProductRepository productRepository,
                                      PlatformTransactionManager transactionManager) {
        this.dataSource = dataSource;
        this.productRepository = productRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public String laboratoryId() {
        return LABORATORY_ID;
    }

    @Override
    @Transactional
    public ResetResult reset() {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        new ResourceDatabasePopulator(SEED).populate(connection);
        return new ResetResult(LABORATORY_ID, "product table truncated and re-seeded with "
                + productRepository.count() + " synthetic products");
    }

    /** First start: seed only when the table is empty, never overwrite user experiments. */
    @Override
    public void run(ApplicationArguments args) {
        // Self-invocation: calling this.reset() bypasses the proxy, so its @Transactional would be IGNORED and
        // DataSourceUtils would hand out an unbound connection. A programmatic transaction makes it explicit.
        transactionTemplate.executeWithoutResult(status -> {
            if (productRepository.count() == 0) {
                reset();
            }
        });
    }
}
