package com.numi.modules.transaction.mapper;

import com.numi.modules.category.entity.Category;
import com.numi.modules.transaction.dto.CategorySummary;
import com.numi.modules.transaction.dto.TransactionResponse;
import com.numi.modules.transaction.entity.Transaction;
import org.mapstruct.Mapper;

@Mapper
public interface TransactionMapper {

    TransactionResponse toResponse(Transaction transaction);

    CategorySummary toSummary(Category category);
}
