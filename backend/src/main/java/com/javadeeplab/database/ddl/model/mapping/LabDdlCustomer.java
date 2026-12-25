package com.javadeeplab.database.ddl.model.mapping;

/**
 * Plain POJO mapped only by the lab's own {@code labs-ddl/customer-v1.orm.xml} and
 * {@code labs-ddl/customer-v4-longer.orm.xml} resources, never by an {@code @Entity} annotation. The application
 * persistence unit scans {@code @Entity} classes under {@code com.javadeeplab} and {@code META-INF/orm.xml}, so it
 * never sees this class or its lab-only mappings and its {@code spring.jpa.hibernate.ddl-auto: validate} startup check
 * stays green. The lab builds a separate Hibernate {@code MetadataSources} registry for each variant and always
 * destroys it in a finally block.
 */
public class LabDdlCustomer {

    private Long id;
    private String name;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
