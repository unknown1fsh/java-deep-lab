package com.javadeeplab.database.ddl.model.mapping;

/**
 * Plain POJO mapped only by the lab's {@code labs-ddl/customer-v2-nickname.orm.xml} resource: id, name and the added
 * nickname column. It carries no JPA annotations and is never part of the application's main persistence unit.
 */
public class LabDdlCustomerWithNickname {

    private Long id;
    private String name;
    private String nickname;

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

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }
}
