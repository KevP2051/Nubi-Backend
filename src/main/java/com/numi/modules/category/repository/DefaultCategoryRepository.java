package com.numi.modules.category.repository;

import com.numi.modules.category.entity.DefaultCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DefaultCategoryRepository extends JpaRepository<DefaultCategory, UUID> {

    List<DefaultCategory> findAllByOrderByTypeAscSortOrderAsc();
}
