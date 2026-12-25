package com.javadeeplab.database.ddl.model.mapping;

/**
 * Plain POJO mapped only by the lab's {@code labs-ddl/customer-v3-renamed.orm.xml} resource: id and the renamed
 * fullName mapped to full_name NOT NULL. It carries no JPA annotations and is never part of the application's main
 * persistence unit.
 */
public class LabDdlCustomerRenamed {

    private Long id;
    private String fullName;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }
}
