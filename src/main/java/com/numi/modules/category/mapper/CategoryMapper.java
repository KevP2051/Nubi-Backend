package com.numi.modules.category.mapper;

import com.numi.modules.category.dto.CategoryResponse;
import com.numi.modules.category.entity.Category;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper
public interface CategoryMapper {

    CategoryResponse toResponse(Category category);

    List<CategoryResponse> toResponseList(List<Category> categories);
}
