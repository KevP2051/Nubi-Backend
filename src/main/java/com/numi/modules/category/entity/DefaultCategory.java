package com.numi.modules.category.entity;

import com.numi.common.domain.BaseEntity;
import com.numi.common.enums.TransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "default_categories")
@Getter
@Setter
public class DefaultCategory extends BaseEntity {

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "icon", nullable = false, length = 50)
    private String icon;

    @Column(name = "color", nullable = false, length = 7)
    private String color;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private TransactionType type;

    @Column(name = "system_key", length = 30)
    private String systemKey;

    @Column(name = "sort_order", nullable = false)
    private Short sortOrder;
}
